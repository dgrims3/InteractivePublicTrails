package com.example.interactivepublictrails.domain.model

import com.google.android.gms.maps.model.LatLng

data class Trail(
    val points: List<LatLng>,
    val name: String?,
    val lengthMiles: Double?,
    val allowedUses: List<String>,
)
