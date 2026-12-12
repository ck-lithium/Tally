package io.github.cklithium.tally

import android.app.Application
import android.util.Log
import kotlinx.coroutines.launch

class TallyApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // First run loads the bundled foods and recipes; later app versions merge newer bundled data.
        container.scope.launch {
            runCatching { container.seeds.ensureSeeded() }.onFailure { Log.e("Tally", "Seeding failed", it) }
        }
    }
}
