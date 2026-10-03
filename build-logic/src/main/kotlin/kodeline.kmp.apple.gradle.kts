// The modules the native macOS app shares (through :apple's framework): the same JVM target as every
// module, plus macosArm64. Opt-in, so :ui:desktop and :app (Compose, Swing, jpackage) stay JVM only.
plugins {
    id("kodeline.kmp")
}

kotlin {
    macosArm64()
}
