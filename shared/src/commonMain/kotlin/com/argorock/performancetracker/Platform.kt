package com.kodeline.performancetracker

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform