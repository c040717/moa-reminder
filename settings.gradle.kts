pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // 카카오 로그인 SDK
        maven("https://devrepo.kakao.com/nexus/content/groups/public/")
    }
}
rootProject.name = "TeamApp"
include(":app")
