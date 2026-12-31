plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

// Pastas de build em outro disco, quando a máquina pede (ver `compilar`)
providers.environmentVariable("FURINAR_BUILD").orNull?.let { raiz ->
    allprojects { layout.buildDirectory = file("$raiz/$name") }
}
