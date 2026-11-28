package com.l0kayata.locationinfo

import android.app.Application
import com.l0kayata.locationinfo.di.AppContainer
import com.l0kayata.locationinfo.di.DefaultAppContainer

class LocationInfoApplication : Application() {
    val appContainer: AppContainer by lazy {
        DefaultAppContainer(applicationContext)
    }
}
