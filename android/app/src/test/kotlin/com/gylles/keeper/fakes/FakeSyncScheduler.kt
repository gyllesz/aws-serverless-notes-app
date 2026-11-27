package com.gylles.keeper.fakes

import com.gylles.keeper.data.SyncScheduler

class FakeSyncScheduler : SyncScheduler {
    var requests = 0
    override fun requestSync() {
        requests++
    }

    override fun schedulePeriodic() = Unit
}
