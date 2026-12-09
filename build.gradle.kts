plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.aboutlibraries) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.spotless)
    alias(libs.plugins.version.catalog.update)
}

spotless {
    val ktlintVersion = libs.versions.ktlint.get()
    kotlinGradle {
        target("**/*.gradle.kts")
        // **/.gradle/** also covers app/.gradle, where the node-gradle plugin
        // unpacks pnpm (which ships its own Markdown and script files).
        // **/.claude/worktrees/** excludes other branches' checked-out trees:
        // repo hygiene so spotlessApply never rewrites a foreign working copy.
        // **/node_modules/** is :app:pnpmInstall's output; scanning it would read
        // another task's output without a declared dependency.
        targetExclude("**/build/**", "**/.gradle/**", "**/node_modules/**", "**/.claude/worktrees/**")
        ktlint(ktlintVersion)
    }
    format("markdown") {
        target("**/*.md")
        targetExclude(
            "**/build/**",
            "**/.gradle/**",
            ".idea/**",
            ".kotlin/**",
            // .superpowers/** is gitignored agent scratch (brainstorm/SDD artefacts) that is never committed.
            ".superpowers/**",
            "**/node_modules/**",
            "**/.claude/worktrees/**",
        )
        endWithNewline()
    }
}

versionCatalogUpdate {
    sortByKey.set(true)
    keep {
        keepUnusedVersions.set(true)
    }
}
