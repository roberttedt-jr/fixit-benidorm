package com.fixit.benidorm.ui.incident

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.annotation.ColorInt
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import com.fixit.benidorm.R
import com.fixit.benidorm.data.model.IncidentPriority
import com.fixit.benidorm.data.model.IncidentStatus
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory

object IncidentVisuals {
    @DrawableRes
    val UNIFIED_INCIDENT_ICON_RES: Int = R.drawable.ic_incident_warning

    const val SAVED_MARKER_ANCHOR_U = 0.5f
    const val SAVED_MARKER_ANCHOR_V = 0.94f

    data class BadgeStyle(
        @StringRes val textRes: Int,
        @ColorRes val backgroundRes: Int,
        @ColorRes val textColorRes: Int,
        @ColorInt val mapMarkerColor: Int = Color.parseColor("#006494")
    )

    fun resolveStatusStyle(status: IncidentStatus): BadgeStyle = when (status) {
        IncidentStatus.PENDIENTE -> BadgeStyle(
            textRes = R.string.status_pending,
            backgroundRes = R.color.status_pending_bg,
            textColorRes = R.color.status_pending_text,
            mapMarkerColor = Color.parseColor("#B45309")
        )

        IncidentStatus.EN_REVISION -> BadgeStyle(
            textRes = R.string.status_in_review,
            backgroundRes = R.color.status_in_review_bg,
            textColorRes = R.color.status_in_review_text,
            mapMarkerColor = Color.parseColor("#006494")
        )

        IncidentStatus.ASIGNADA -> BadgeStyle(
            textRes = R.string.status_assigned,
            backgroundRes = R.color.status_assigned_bg,
            textColorRes = R.color.status_assigned_text,
            mapMarkerColor = Color.parseColor("#6D28D9")
        )

        IncidentStatus.EN_PROCESO -> BadgeStyle(
            textRes = R.string.status_in_progress,
            backgroundRes = R.color.status_in_progress_bg,
            textColorRes = R.color.status_in_progress_text,
            mapMarkerColor = Color.parseColor("#008B8B")
        )

        IncidentStatus.RESUELTA -> BadgeStyle(
            textRes = R.string.status_resolved,
            backgroundRes = R.color.status_resolved_bg,
            textColorRes = R.color.status_resolved_text,
            mapMarkerColor = Color.parseColor("#15803D")
        )

        IncidentStatus.RECHAZADA -> BadgeStyle(
            textRes = R.string.status_rejected,
            backgroundRes = R.color.status_rejected_bg,
            textColorRes = R.color.status_rejected_text,
            mapMarkerColor = Color.parseColor("#991B1B")
        )
    }

    fun resolvePriorityStyle(priority: IncidentPriority): BadgeStyle = when (priority) {
        IncidentPriority.BAJA -> BadgeStyle(
            textRes = R.string.priority_low,
            backgroundRes = R.color.priority_low_bg,
            textColorRes = R.color.priority_low_text
        )

        IncidentPriority.MEDIA -> BadgeStyle(
            textRes = R.string.priority_medium,
            backgroundRes = R.color.priority_medium_bg,
            textColorRes = R.color.priority_medium_text
        )

        IncidentPriority.ALTA -> BadgeStyle(
            textRes = R.string.priority_high,
            backgroundRes = R.color.priority_high_bg,
            textColorRes = R.color.priority_high_text
        )
    }

    fun createSavedIncidentMarkerDescriptor(
        context: Context,
        status: IncidentStatus
    ): BitmapDescriptor {
        val density = context.resources.displayMetrics.density
        val widthPx = (42f * density).toInt().coerceAtLeast(42)
        val heightPx = (50f * density).toInt().coerceAtLeast(50)

        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val centerX = widthPx / 2f
        val headCenterY = 18.5f * density
        val headRadius = 15.5f * density
        val tipY = heightPx - (2.5f * density)

        val pinPath = Path().apply {
            moveTo(centerX, tipY)
            cubicTo(
                centerX - (7f * density),
                headCenterY + (14f * density),
                centerX - headRadius,
                headCenterY + (6.5f * density),
                centerX - headRadius,
                headCenterY
            )
            arcTo(
                centerX - headRadius,
                headCenterY - headRadius,
                centerX + headRadius,
                headCenterY + headRadius,
                180f,
                180f,
                false
            )
            cubicTo(
                centerX + headRadius,
                headCenterY + (6.5f * density),
                centerX + (7f * density),
                headCenterY + (14f * density),
                centerX,
                tipY
            )
            close()
        }

        val statusStyle = resolveStatusStyle(status)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = statusStyle.mapMarkerColor
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.3f * density
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            color = Color.WHITE
        }

        canvas.drawPath(pinPath, fillPaint)
        canvas.drawPath(pinPath, borderPaint)

        val rawDrawable = ContextCompat.getDrawable(context, UNIFIED_INCIDENT_ICON_RES)?.mutate()
        if (rawDrawable != null) {
            val wrapped = DrawableCompat.wrap(rawDrawable)
            DrawableCompat.setTint(wrapped, Color.WHITE)
            val iconHalfSize = (10f * density).toInt()
            val iconCenterY = (headCenterY - (0.5f * density)).toInt()
            wrapped.setBounds(
                (centerX.toInt() - iconHalfSize),
                (iconCenterY - iconHalfSize),
                (centerX.toInt() + iconHalfSize),
                (iconCenterY + iconHalfSize)
            )
            wrapped.draw(canvas)
        }

        return BitmapDescriptorFactory.fromBitmap(bitmap)
    }
}
