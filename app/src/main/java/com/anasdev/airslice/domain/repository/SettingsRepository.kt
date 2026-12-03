package com.anasdev.airslice.domain.repository

import com.anasdev.airslice.domain.model.AppLanguage
import com.anasdev.airslice.domain.model.AppTheme
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    fun getAppTheme(): Flow<AppTheme>
    suspend fun setAppTheme(theme: AppTheme)

    fun getAppLanguage(): Flow<AppLanguage>
    suspend fun setAppLanguage(language: AppLanguage)

    fun getRequirePinAuth(): Flow<Boolean>
    suspend fun setRequirePinAuth(requirePin: Boolean)

    fun getShowHiddenFiles(): Flow<Boolean>
    suspend fun setShowHiddenFiles(showHidden: Boolean)

    fun getServerPort(): Flow<Int>
    suspend fun setServerPort(port: Int)

    fun getKeepScreenOn(): Flow<Boolean>
    suspend fun setKeepScreenOn(keepScreenOn: Boolean)

    /** Absolute paths of the folders guests may see. Empty set = share everything. */
    fun getSharedFolders(): Flow<Set<String>>
    suspend fun setSharedFolders(folders: Set<String>)
}
