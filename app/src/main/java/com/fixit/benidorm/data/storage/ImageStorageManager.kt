package com.fixit.benidorm.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID

enum class ImageStorageError {
    SOURCE_UNREADABLE,
    UNSUPPORTED_OR_CORRUPTED_IMAGE,
    DRAFT_FILE_MISSING,
    STORAGE_WRITE_FAILED
}

sealed interface ImageStorageResult<out T> {
    data class Success<out T>(val data: T) : ImageStorageResult<T>
    data class Failure(val error: ImageStorageError) : ImageStorageResult<Nothing>
}

class ImageStorageManager(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val appContext = context.applicationContext
    private val baseFilesDir: File get() = appContext.filesDir

    private val thumbnailCache = object : LruCache<String, Bitmap>(8 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    suspend fun importDraftPhotoFromUri(sourceUri: Uri): ImageStorageResult<String> =
        withContext(ioDispatcher) {
            importDraftPhotoFromStreams(
                openStream = { appContext.contentResolver.openInputStream(sourceUri) }
            )
        }

    suspend fun importDraftPhotoFromStreams(
        openStream: () -> InputStream?
    ): ImageStorageResult<String> = withContext(ioDispatcher) {
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        try {
            val headerStream = openStream()
                ?: return@withContext ImageStorageResult.Failure(ImageStorageError.SOURCE_UNREADABLE)
            headerStream.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            }
        } catch (e: Exception) {
            return@withContext ImageStorageResult.Failure(ImageStorageError.SOURCE_UNREADABLE)
        }

        val rawWidth = boundsOptions.outWidth
        val rawHeight = boundsOptions.outHeight
        val detectedMime = boundsOptions.outMimeType?.lowercase()
        if (rawWidth <= 0 || rawHeight <= 0 ||
            (detectedMime != null && !detectedMime.startsWith("image/"))
        ) {
            return@withContext ImageStorageResult.Failure(
                ImageStorageError.UNSUPPORTED_OR_CORRUPTED_IMAGE
            )
        }

        val exifOrientation = try {
            openStream()?.use { exifStream ->
                ExifInterface(exifStream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(rawWidth, rawHeight, MAX_STORED_DIMENSION_PX)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val decodedBitmap = try {
            val pixelStream = openStream()
                ?: return@withContext ImageStorageResult.Failure(ImageStorageError.SOURCE_UNREADABLE)
            pixelStream.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            }
        } catch (_: OutOfMemoryError) {
            return@withContext ImageStorageResult.Failure(ImageStorageError.STORAGE_WRITE_FAILED)
        } catch (_: Exception) {
            return@withContext ImageStorageResult.Failure(ImageStorageError.SOURCE_UNREADABLE)
        } ?: return@withContext ImageStorageResult.Failure(
            ImageStorageError.UNSUPPORTED_OR_CORRUPTED_IMAGE
        )

        val transformedBitmap = try {
            applyExifAndScale(decodedBitmap, exifOrientation, MAX_STORED_DIMENSION_PX)
        } finally {
        }
        if (transformedBitmap !== decodedBitmap) {
            decodedBitmap.recycle()
        }

        val opaqueBitmap = if (transformedBitmap.hasAlpha()) {
            val flattened = Bitmap.createBitmap(
                transformedBitmap.width,
                transformedBitmap.height,
                Bitmap.Config.ARGB_8888
            )
            val canvas = Canvas(flattened)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(transformedBitmap, 0f, 0f, null)
            transformedBitmap.recycle()
            flattened
        } else {
            transformedBitmap
        }

        val draftsDir = File(baseFilesDir, DRAFTS_RELATIVE_DIR)
        if (!draftsDir.exists() && !draftsDir.mkdirs()) {
            opaqueBitmap.recycle()
            return@withContext ImageStorageResult.Failure(ImageStorageError.STORAGE_WRITE_FAILED)
        }

        val fileName = "draft_${UUID.randomUUID()}.jpg"
        val targetFile = File(draftsDir, fileName)
        val relativePath = "$DRAFTS_RELATIVE_DIR/$fileName"

        return@withContext try {
            FileOutputStream(targetFile).use { out ->
                val compressed = opaqueBitmap.compress(
                    Bitmap.CompressFormat.JPEG,
                    JPEG_QUALITY,
                    out
                )
                out.flush()
                if (!compressed) {
                    throw IOException("Bitmap.compress returned false")
                }
            }
            if (!targetFile.exists() || targetFile.length() <= 0L) {
                targetFile.delete()
                ImageStorageResult.Failure(ImageStorageError.STORAGE_WRITE_FAILED)
            } else {
                ImageStorageResult.Success(relativePath)
            }
        } catch (_: Exception) {
            targetFile.delete()
            ImageStorageResult.Failure(ImageStorageError.STORAGE_WRITE_FAILED)
        } finally {
            opaqueBitmap.recycle()
        }
    }

    suspend fun promoteDraftToSavedPhoto(
        draftRelativePath: String
    ): ImageStorageResult<String> = withContext(ioDispatcher) {
        val draftFile = resolveRelativeFile(draftRelativePath)
        if (draftFile == null || !draftFile.exists() || !draftFile.isFile || draftFile.length() <= 0L) {
            return@withContext ImageStorageResult.Failure(ImageStorageError.DRAFT_FILE_MISSING)
        }

        if (isSavedIncidentPhotoPath(draftRelativePath)) {
            return@withContext ImageStorageResult.Success(draftRelativePath)
        }

        val savedDir = File(baseFilesDir, SAVED_RELATIVE_DIR)
        if (!savedDir.exists() && !savedDir.mkdirs()) {
            return@withContext ImageStorageResult.Failure(ImageStorageError.STORAGE_WRITE_FAILED)
        }

        val savedFileName = "inc_${UUID.randomUUID()}.jpg"
        val savedFile = File(savedDir, savedFileName)
        val savedRelativePath = "$SAVED_RELATIVE_DIR/$savedFileName"

        return@withContext try {
            draftFile.inputStream().use { input ->
                FileOutputStream(savedFile).use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            }
            if (!savedFile.exists() || savedFile.length() <= 0L) {
                savedFile.delete()
                ImageStorageResult.Failure(ImageStorageError.STORAGE_WRITE_FAILED)
            } else {
                ImageStorageResult.Success(savedRelativePath)
            }
        } catch (_: Exception) {
            savedFile.delete()
            ImageStorageResult.Failure(ImageStorageError.STORAGE_WRITE_FAILED)
        }
    }

    suspend fun doesRelativePhotoExist(relativePath: String?): Boolean =
        withContext(ioDispatcher) {
            val file = resolveRelativeFile(relativePath) ?: return@withContext false
            file.exists() && file.isFile && file.length() > 0L
        }

    suspend fun deleteDraftPhotoIfTemp(relativePath: String?): Boolean =
        withContext(ioDispatcher) {
            if (relativePath.isNullOrBlank() || !isDraftPhotoPath(relativePath)) {
                return@withContext false
            }
            evictCachedThumbnailsForPath(relativePath)
            val file = resolveRelativeFile(relativePath) ?: return@withContext false
            if (file.exists() && file.isFile) {
                file.delete()
            } else {
                false
            }
        }

    suspend fun rollbackCommittedSavedPhoto(savedRelativePath: String?): Boolean =
        withContext(ioDispatcher) {
            if (savedRelativePath.isNullOrBlank() || !isSavedIncidentPhotoPath(savedRelativePath)) {
                return@withContext false
            }
            evictCachedThumbnailsForPath(savedRelativePath)
            val file = resolveRelativeFile(savedRelativePath) ?: return@withContext false
            if (file.exists() && file.isFile) {
                file.delete()
            } else {
                false
            }
        }

    suspend fun cleanupAbandonedDrafts(
        activeDraftRelativePath: String? = null,
        maxAgeMillis: Long = DEFAULT_ABANDONED_DRAFT_MAX_AGE_MILLIS,
        nowMillis: Long = System.currentTimeMillis()
    ): Int = withContext(ioDispatcher) {
        val draftsDir = File(baseFilesDir, DRAFTS_RELATIVE_DIR)
        if (!draftsDir.exists() || !draftsDir.isDirectory) return@withContext 0

        val activeFileCanonical = resolveRelativeFile(activeDraftRelativePath)?.canonicalPath
        var deletedCount = 0

        draftsDir.listFiles()?.forEach { candidate ->
            if (!candidate.isFile) return@forEach
            val isSameAsActive = activeFileCanonical != null &&
                runCatching { candidate.canonicalPath == activeFileCanonical }.getOrDefault(false)
            if (isSameAsActive) return@forEach

            val ageMillis = (nowMillis - candidate.lastModified()).coerceAtLeast(0L)
            if (ageMillis >= maxAgeMillis) {
                if (candidate.delete()) {
                    deletedCount++
                }
            }
        }
        deletedCount
    }

    suspend fun loadThumbnailBitmap(
        relativePath: String?,
        targetMaxDimensionPx: Int = DEFAULT_PREVIEW_MAX_DIMENSION_PX
    ): Bitmap? = withContext(ioDispatcher) {
        if (relativePath.isNullOrBlank()) return@withContext null
        val cacheKey = "$relativePath@$targetMaxDimensionPx"
        synchronized(thumbnailCache) {
            thumbnailCache.get(cacheKey)?.takeIf { !it.isRecycled }
        }?.let { return@withContext it }

        val file = resolveRelativeFile(relativePath) ?: return@withContext null
        if (!file.exists() || !file.isFile || file.length() <= 0L) return@withContext null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(
                bounds.outWidth,
                bounds.outHeight,
                targetMaxDimensionPx
            )
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = runCatching {
            BitmapFactory.decodeFile(file.absolutePath, options)
        }.getOrNull() ?: return@withContext null

        synchronized(thumbnailCache) {
            thumbnailCache.put(cacheKey, bitmap)
        }
        bitmap
    }

    fun isDraftPhotoPath(relativePath: String?): Boolean {
        val normalized = normalizeRelativePath(relativePath) ?: return false
        return normalized.startsWith("$DRAFTS_RELATIVE_DIR/")
    }

    fun isSavedIncidentPhotoPath(relativePath: String?): Boolean {
        val normalized = normalizeRelativePath(relativePath) ?: return false
        return normalized.startsWith("$SAVED_RELATIVE_DIR/")
    }

    internal fun resolveRelativeFile(relativePath: String?): File? {
        val normalized = normalizeRelativePath(relativePath) ?: return null
        val candidate = File(baseFilesDir, normalized)
        return runCatching {
            val baseCanonical = baseFilesDir.canonicalPath
            val candidateCanonical = candidate.canonicalPath
            if (candidateCanonical.startsWith(baseCanonical)) candidate else null
        }.getOrNull()
    }

    private fun normalizeRelativePath(relativePath: String?): String? {
        if (relativePath.isNullOrBlank()) return null
        val cleaned = relativePath.trim().replace('\\', '/').trimStart('/')
        if (cleaned.isEmpty() || cleaned.contains("..")) return null
        return cleaned
    }

    private fun evictCachedThumbnailsForPath(relativePath: String) {
        synchronized(thumbnailCache) {
            val keysToRemove = thumbnailCache.snapshot().keys.filter {
                it.startsWith("$relativePath@")
            }
            keysToRemove.forEach { thumbnailCache.remove(it) }
        }
    }

    companion object {
        const val DRAFTS_RELATIVE_DIR = "incident_photos/drafts"
        const val SAVED_RELATIVE_DIR = "incident_photos/saved"

        const val MAX_STORED_DIMENSION_PX = 1_600
        const val DEFAULT_PREVIEW_MAX_DIMENSION_PX = 720
        const val LIST_THUMBNAIL_MAX_DIMENSION_PX = 240
        private const val JPEG_QUALITY = 85
        private const val DEFAULT_ABANDONED_DRAFT_MAX_AGE_MILLIS = 12L * 60L * 60L * 1_000L

        internal fun calculateInSampleSize(
            rawWidth: Int,
            rawHeight: Int,
            maxDimensionPx: Int
        ): Int {
            var inSampleSize = 1
            val largestSide = maxOf(rawWidth, rawHeight)
            if (largestSide > maxDimensionPx) {
                while ((largestSide / (inSampleSize * 2)) >= maxDimensionPx) {
                    inSampleSize *= 2
                }
            }
            return inSampleSize.coerceAtLeast(1)
        }

        internal fun applyExifAndScale(
            source: Bitmap,
            exifOrientation: Int,
            maxDimensionPx: Int
        ): Bitmap {
            val matrix = Matrix()
            when (exifOrientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> {
                    matrix.setScale(-1f, 1f)
                }

                ExifInterface.ORIENTATION_ROTATE_180 -> {
                    matrix.setRotate(180f)
                }

                ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                    matrix.setRotate(180f)
                    matrix.postScale(-1f, 1f)
                }

                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.setRotate(90f)
                    matrix.postScale(-1f, 1f)
                }

                ExifInterface.ORIENTATION_ROTATE_90 -> {
                    matrix.setRotate(90f)
                }

                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.setRotate(-90f)
                    matrix.postScale(-1f, 1f)
                }

                ExifInterface.ORIENTATION_ROTATE_270 -> {
                    matrix.setRotate(-90f)
                }
            }

            val swapsAxes = exifOrientation == ExifInterface.ORIENTATION_ROTATE_90 ||
                exifOrientation == ExifInterface.ORIENTATION_ROTATE_270 ||
                exifOrientation == ExifInterface.ORIENTATION_TRANSPOSE ||
                exifOrientation == ExifInterface.ORIENTATION_TRANSVERSE

            val orientedWidth = if (swapsAxes) source.height else source.width
            val orientedHeight = if (swapsAxes) source.width else source.height
            val largestOrientedSide = maxOf(orientedWidth, orientedHeight)

            if (largestOrientedSide > maxDimensionPx) {
                val scale = maxDimensionPx.toFloat() / largestOrientedSide.toFloat()
                matrix.postScale(scale, scale)
            }

            if (matrix.isIdentity) {
                return source
            }

            return Bitmap.createBitmap(
                source,
                0,
                0,
                source.width,
                source.height,
                matrix,
                true
            )
        }
    }
}
