// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.google.gms.google.services) apply false
    alias(libs.plugins.navigation.safeargs) apply false
}

// Redirect build output outside OneDrive to prevent file-locking issues during sync.
// All compiled artifacts go to C:\AndroidBuilds\AutoCare\<module>\build
subprojects {
    layout.buildDirectory.set(file("C:/AndroidBuilds/AutoCare/${project.name}/build"))
}
