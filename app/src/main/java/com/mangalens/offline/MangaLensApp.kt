package com.mangalens.offline

import android.app.Application
import com.mangalens.offline.data.GlossaryRepository
import com.mangalens.offline.data.MemoryBudgetManager
import com.mangalens.offline.data.ProjectRepository
import com.mangalens.offline.data.SettingsRepository
import com.mangalens.offline.pipeline.OnnxModelManager
import com.mangalens.offline.pipeline.TranslationPipeline

class MangaLensApp : Application() {
    lateinit var memoryManager: MemoryBudgetManager
        private set
    lateinit var modelManager: OnnxModelManager
        private set
    lateinit var projectRepository: ProjectRepository
        private set
    lateinit var glossaryRepository: GlossaryRepository
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var pipeline: TranslationPipeline
        private set

    override fun onCreate() {
        super.onCreate()
        memoryManager = MemoryBudgetManager(this)
        modelManager = OnnxModelManager(this)
        projectRepository = ProjectRepository(this)
        glossaryRepository = GlossaryRepository(this)
        settingsRepository = SettingsRepository(this)
        pipeline = TranslationPipeline(projectRepository, modelManager, memoryManager)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            modelManager.releaseActiveSession()
        }
    }
}
