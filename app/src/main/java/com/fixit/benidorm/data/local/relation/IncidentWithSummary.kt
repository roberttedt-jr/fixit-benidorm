package com.fixit.benidorm.data.local.relation

import androidx.room.Embedded
import androidx.room.Relation
import com.fixit.benidorm.data.local.entity.Category
import com.fixit.benidorm.data.local.entity.Incident
import com.fixit.benidorm.data.local.entity.Photo
import com.fixit.benidorm.data.local.entity.Zone

data class IncidentWithSummary(
    @Embedded val incident: Incident,
    @Relation(parentColumn = "idCategoria", entityColumn = "idCategoria")
    val category: Category,
    @Relation(parentColumn = "idZona", entityColumn = "idZona")
    val zone: Zone,
    @Relation(parentColumn = "idIncidencia", entityColumn = "idIncidencia")
    val photos: List<Photo> = emptyList()
) {
    val primaryPhotoPath: String?
        get() = photos.minByOrNull { it.uploadDate }?.imagePath
}
