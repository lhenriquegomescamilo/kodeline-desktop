package com.kodeline.performancetracker

import com.kodeline.performancetracker.application.RecordMeasurement
import org.koin.core.module.Module
import org.koin.dsl.module

// The one place the Koin graph is assembled. Each entry point passes the adapters for its
// platform; nothing in the UI names an adapter.
fun appModules(infrastructure: Module): List<Module> = listOf(
    infrastructure,
    module {
        factory { RecordMeasurement(get()) }
    },
)
