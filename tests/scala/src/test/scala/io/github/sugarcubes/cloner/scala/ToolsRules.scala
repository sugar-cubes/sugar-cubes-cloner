package io.github.sugarcubes.cloner.scala

import io.github.sugarcubes.cloner.enhancement.{ClassHierarchy, ClassInfo, ClassMasks}
import io.github.sugarcubes.cloner.tools.BuildBytecode

import java.util.Optional

/** The rules of the build tools, read from the class files on the classpath of the tests. */
object ToolsRules {

  private val hierarchy = new ClassHierarchy(ClassMasks.of(java.util.Collections.singletonList("**"))) {

    override def find(name: String): ClassInfo = {
      val resource = getClass.getClassLoader.getResourceAsStream(name + ".class")
      if (resource == null) null
      else try ClassInfo.read(readAll(resource), BuildBytecode.ASM) finally resource.close()
    }

    override def isLocal(name: String): Boolean = false

  }

  private def readAll(in: java.io.InputStream): Array[Byte] = {
    val out = new java.io.ByteArrayOutputStream
    val buffer = new Array[Byte](8192)
    var n = in.read(buffer)
    while (n >= 0) {
      out.write(buffer, 0, n)
      n = in.read(buffer)
    }
    out.toByteArray
  }

  /** Why the build tools give the class no copy constructor, if they do not. */
  def neverCopied(type_ : Class[_]): Optional[String] = hierarchy.neverCopied(type_.getName.replace('.', '/'))

}
