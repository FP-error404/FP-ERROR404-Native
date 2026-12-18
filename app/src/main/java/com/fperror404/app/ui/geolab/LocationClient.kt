package com.fperror404.app.ui.geolab

import android.location.Location

/** Source of one foreground location fix. Lets [GeoLabViewModel] be tested without Android. */
interface LocationClient {
    suspend fun getCurrentFineLocation(): Location
}
