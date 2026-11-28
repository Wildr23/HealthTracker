package com.gymtracker.app.widget

import com.gymtracker.app.data.db.GymTrackerDatabase
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.SupplementRepository
import com.gymtracker.app.data.scale.ScaleReadingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun database(): GymTrackerDatabase
    fun prefsRepo(): UserPreferencesRepository
    fun supplementRepository(): SupplementRepository
    fun scaleReadingsRepository(): ScaleReadingsRepository
}
