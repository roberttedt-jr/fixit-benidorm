package com.fixit.benidorm.ui.home

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.fixit.benidorm.FixItApplication
import com.fixit.benidorm.R
import com.fixit.benidorm.data.local.relation.IncidentWithSummary
import com.fixit.benidorm.data.storage.ImageStorageManager
import com.fixit.benidorm.databinding.ItemIncidentBinding
import com.fixit.benidorm.ui.incident.IncidentVisuals
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class IncidentAdapter(
    private val imageStorageManager: ImageStorageManager? = null,
    private val onIncidentClick: (IncidentWithSummary) -> Unit
) : ListAdapter<IncidentWithSummary, IncidentAdapter.IncidentViewHolder>(DiffCallback) {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): IncidentViewHolder {
        val binding = ItemIncidentBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return IncidentViewHolder(binding, onIncidentClick)
    }

    override fun onBindViewHolder(holder: IncidentViewHolder, position: Int) {
        holder.bind(getItem(position), imageStorageManager)
    }

    class IncidentViewHolder(
        private val binding: ItemIncidentBinding,
        private val onIncidentClick: (IncidentWithSummary) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {
        private val dateFormatter = SimpleDateFormat("dd/MM/yyyy", Locale("es", "ES"))
        private var imageLoadJob: Job? = null

        fun bind(item: IncidentWithSummary, explicitStorageManager: ImageStorageManager?) {
            val context = binding.root.context
            val incident = item.incident

            binding.textIncidentTitle.text = incident.title
            binding.textCategoryAndZone.text = context.getString(
                R.string.incident_category_zone_format,
                item.category.name,
                item.zone.name,
                item.zone.postalCode
            )
            binding.textIncidentDescription.text = incident.description

            val formattedDate = dateFormatter.format(Date(incident.creationDate))
            binding.textIncidentDate.text = formattedDate

            binding.imageCategoryIcon.setImageResource(IncidentVisuals.UNIFIED_INCIDENT_ICON_RES)
            binding.imageCategoryIcon.contentDescription = null

            imageLoadJob?.cancel()
            val photoPath = item.primaryPhotoPath
            val storageManager = explicitStorageManager
                ?: (context.applicationContext as? FixItApplication)?.container?.imageStorageManager

            if (photoPath != null && storageManager != null) {
                binding.imageCategoryIcon.isVisible = false
                binding.imageIncidentThumbnail.isVisible = true
                binding.imageIncidentThumbnail.setImageBitmap(null)

                val scope = binding.root.findViewTreeLifecycleOwner()?.lifecycleScope
                if (scope != null) {
                    imageLoadJob = scope.launch {
                        val bitmap = storageManager.loadThumbnailBitmap(photoPath, 160)
                        if (item.primaryPhotoPath == photoPath) {
                            if (bitmap != null) {
                                binding.imageIncidentThumbnail.setImageBitmap(bitmap)
                            } else {
                                binding.imageIncidentThumbnail.isVisible = false
                                binding.imageCategoryIcon.isVisible = true
                            }
                        }
                    }
                }
            } else {
                binding.imageIncidentThumbnail.setImageBitmap(null)
                binding.imageIncidentThumbnail.isVisible = false
                binding.imageCategoryIcon.isVisible = true
            }

            val statusStyle = IncidentVisuals.resolveStatusStyle(incident.status)
            val statusLabel = context.getString(statusStyle.textRes)
            binding.chipStatus.text = context.getString(R.string.status_badge_format, statusLabel)
            binding.chipStatus.chipBackgroundColor =
                ColorStateList.valueOf(ContextCompat.getColor(context, statusStyle.backgroundRes))
            binding.chipStatus.setTextColor(
                ContextCompat.getColor(context, statusStyle.textColorRes)
            )

            val priorityStyle = IncidentVisuals.resolvePriorityStyle(incident.priority)
            val priorityLabel = context.getString(priorityStyle.textRes)
            binding.chipPriority.text = priorityLabel
            binding.chipPriority.chipBackgroundColor =
                ColorStateList.valueOf(ContextCompat.getColor(context, priorityStyle.backgroundRes))
            binding.chipPriority.setTextColor(
                ContextCompat.getColor(context, priorityStyle.textColorRes)
            )

            binding.root.contentDescription = context.getString(
                R.string.incident_card_content_description,
                incident.title,
                item.category.name,
                item.zone.name,
                statusLabel,
                priorityLabel
            )

            binding.root.setOnClickListener { onIncidentClick(item) }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<IncidentWithSummary>() {
        override fun areItemsTheSame(
            oldItem: IncidentWithSummary,
            newItem: IncidentWithSummary
        ): Boolean = oldItem.incident.incidentId == newItem.incident.incidentId

        override fun areContentsTheSame(
            oldItem: IncidentWithSummary,
            newItem: IncidentWithSummary
        ): Boolean = oldItem == newItem
    }
}
