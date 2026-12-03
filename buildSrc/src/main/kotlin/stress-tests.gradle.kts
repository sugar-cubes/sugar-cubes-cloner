// Stress tests of the concurrent code: the tests tagged "stress" (AbstractRandomGraphTests of jdk8), excluded from the
// task test and run by the task stressTest, a part of check. -PstressRounds=<n> sets the number of rounds, 10 by
// default; a long run, e.g. on a server: ./gradlew stressTest -PstressRounds=1000

plugins {
    id("java-conventions")
}

val stressRounds = providers.gradleProperty("stressRounds").orElse("10")

tasks.named<Test>("test") {
    useJUnitPlatform {
        excludeTags("stress")
    }
}

val stressTest = tasks.register<Test>("stressTest") {
    description = "Runs the stress tests of the concurrent code."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform {
        includeTags("stress")
    }
    systemProperty("cloner.stress.rounds", stressRounds.get())
    maxHeapSize = "1g"
    shouldRunAfter(tasks.named("test"))
}

tasks.named("check") {
    dependsOn(stressTest)
}
