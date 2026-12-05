plugins {
    id("java")
    id("pmd")
}

pmd {
    // see config/pmd/ruleset.xml: the rules and why some of them are excluded
    toolVersion = catalogVersion("pmd")
    ruleSetFiles = rootProject.files("config/pmd/ruleset.xml")
    ruleSets = emptyList()
    sourceSets = listOf(project.java.sourceSets["main"])
    isConsoleOutput = true
}
