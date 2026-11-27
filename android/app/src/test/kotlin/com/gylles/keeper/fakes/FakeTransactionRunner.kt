package com.gylles.keeper.fakes

import com.gylles.keeper.data.local.TransactionRunner

/** Counts how often the repository asked for an all-or-nothing block. */
class FakeTransactionRunner : TransactionRunner {
    var runs = 0
    override suspend fun <T> run(block: suspend () -> T): T {
        runs++
        return block()
    }
}
