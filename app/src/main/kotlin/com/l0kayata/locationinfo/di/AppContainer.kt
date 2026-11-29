package com.l0kayata.locationinfo.di

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import com.l0kayata.locationinfo.core.permission.DefaultPermissionRepository
import com.l0kayata.locationinfo.core.permission.PermissionRepository
import com.l0kayata.locationinfo.data.repository.CellRepository
import com.l0kayata.locationinfo.data.repository.DefaultCellRepository
import com.l0kayata.locationinfo.data.repository.DefaultGnssRepository
import com.l0kayata.locationinfo.data.repository.DefaultWifiRepository
import com.l0kayata.locationinfo.data.repository.GnssRepository
import com.l0kayata.locationinfo.data.repository.WifiRepository
import com.l0kayata.locationinfo.data.source.AndroidCellDataSource
import com.l0kayata.locationinfo.data.source.AndroidLocationDataSource
import com.l0kayata.locationinfo.data.source.AndroidWifiDataSource
import com.l0kayata.locationinfo.data.source.GmsLocationDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

interface AppContainer {
    val permissionRepository: PermissionRepository
    val gnssRepository: GnssRepository
    val wifiRepository: WifiRepository
    val cellRepository: CellRepository
}

class DefaultAppContainer(
    applicationContext: Context,
) : AppContainer {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val permissionRepository: PermissionRepository by lazy {
        DefaultPermissionRepository(
            context = applicationContext,
            externalScope = applicationScope,
        )
    }

    private val androidLocationDataSource by lazy {
        AndroidLocationDataSource(context = applicationContext)
    }

    private val gmsLocationDataSource by lazy {
        GmsLocationDataSource(context = applicationContext)
    }

    override val gnssRepository: GnssRepository by lazy {
        DefaultGnssRepository(
            frameworkDataSource = androidLocationDataSource,
            gmsDataSource = gmsLocationDataSource,
            permissionRepository = permissionRepository,
            externalScope = applicationScope,
        )
    }

    private val androidWifiDataSource by lazy {
        AndroidWifiDataSource(context = applicationContext)
    }

    override val wifiRepository: WifiRepository by lazy {
        DefaultWifiRepository(
            wifiDataSource = androidWifiDataSource,
            permissionRepository = permissionRepository,
            externalScope = applicationScope,
        )
    }

    private val androidCellDataSource by lazy {
        AndroidCellDataSource(context = applicationContext)
    }

    override val cellRepository: CellRepository by lazy {
        DefaultCellRepository(
            cellDataSource = androidCellDataSource,
            permissionRepository = permissionRepository,
            externalScope = applicationScope,
        )
    }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
    error("LocalAppContainer is not provided. Wrap your content with CompositionLocalProvider.")
}
