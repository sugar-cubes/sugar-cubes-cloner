plugins {
    id("java")
}

dependencies {
    "compileOnly"(catalogLibrary("narcissus"))
    "compileOnly"(catalogLibrary("asm"))
}
