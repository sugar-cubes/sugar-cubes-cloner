/*
 * Copyright 2017-2026 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.github.sugarcubes.cloner.platform;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarFile;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

/**
 * Classes of the JDK which keep an address or a handle of native memory as a number: a copy by fields would share the
 * memory with the original and use it after it is freed. The scan finds the {@code long} fields named like handles; the
 * platform knows the class ({@link TypeKinds}), or it is in the reviewed list here: it is reached only through objects
 * which are not copied, or it owns no memory.
 *
 * <p>If the test fails on a new JDK, look at the class: can an application hold it, and is the memory freed with the
 * original? Then add it to {@link TypeKinds8}, otherwise to the list.</p>
 */
@EnabledOnOs(value = OS.LINUX, disabledReason = "the list is reviewed for the classes of the JDK for Linux")
class JdkNativeHandlesTest {

    private static final Pattern HANDLE =
        Pattern.compile("(?i).*(addr|ptr|pointer|pdata|handle|native|struct|ctxt|context).*");

    /**
     * Tools, the internals of modules which own no memory by numbers or are not reached from an application, and the
     * peers of the windows of X11.
     */
    private static final List<String> SKIPPED_PACKAGES = Collections.unmodifiableList(Arrays.asList(
        "jdk.vm.", "jdk.graal.", "sun.jvm.", "com.sun.tools.", "jdk.jfr.", "jdk.internal.net.", "jdk.internal.foreign.",
        "com.sun.xml.", "sun.awt.X11", "com.ibm.", "openj9."
    ));

    private static final Set<String> REVIEWED = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
        "com.sun.imageio.plugins.jpeg.JPEGImageReader$JPEGReaderDisposerRecord.pData",
        "com.sun.imageio.plugins.jpeg.JPEGImageWriter$JPEGWriterDisposerRecord.pData",
        "com.sun.imageio.plugins.tiff.TIFFImageWriter.nextIFDPointerPos",
        "com.sun.java.util.jar.pack.NativeUnpack.unpackerPtr",
        "com.sun.media.sound.RIFFReader.filepointer",
        "com.sun.media.sound.RIFFWriter.chunksizepointer",
        "com.sun.media.sound.RIFFWriter.startpointer",
        "java.awt.Cursor$CursorDisposer.pData",
        "java.awt.SplashScreen.splashPtr",
        "java.lang.ClassLoader$NativeLibrary$Unloader.handle",
        "java.lang.ClassLoader$NativeLibrary.handle",
        "java.lang.Thread$FieldHolder.nativeThreadID",
        "java.nio.Buffer.address",
        "java.nio.DirectByteBuffer$Deallocator.address",
        "java.nio.MappedByteBuffer$1.addr",
        "java.util.zip.Deflater$DeflaterZStreamRef.address",
        "java.util.zip.Inflater$InflaterZStreamRef.address",
        "java.util.zip.ZStreamRef.address",
        "jdk.internal.loader.NativeLibraries$NativeLibraryImpl.handle",
        "jdk.internal.loader.NativeLibraries$Unloader.handle",
        "jdk.internal.loader.RawNativeLibraries$RawNativeLibraryImpl.handle",
        "jdk.internal.misc.Signal$NativeHandler.handler",
        "sun.awt.dnd.SunDragSourceContextPeer.nativeCtxt",
        "sun.awt.dnd.SunDropTargetContextPeer$EventDispatcher.nativeCtxt",
        "sun.awt.dnd.SunDropTargetContextPeer.nativeDragContext",
        "sun.awt.image.BufImgSurfaceData$ICMColorData.pData",
        "sun.awt.image.ImageRepresentation.pData",
        "sun.font.FontScaler.nativeScaler",
        "sun.font.FontStrikeDisposer.pScalerContext",
        "sun.font.NativeStrikeDisposer.pNativeScalerContext",
        "sun.font.PhysicalStrike.pScalerContext",
        "sun.font.XRGlyphCacheEntry.glyphInfoPtr",
        "sun.instrument.InstrumentationImpl.mNativeAgent",
        "sun.java2d.DefaultDisposerRecord.dataPointer",
        "sun.java2d.DefaultDisposerRecord.disposerMethodPointer",
        "sun.java2d.cmm.Profile.nativePtr",
        "sun.java2d.jules.JulesTile.pixmanImgPtr",
        "sun.java2d.loops.GraphicsPrimitive.pNativePrim",
        "sun.java2d.marlin.OffHeapArray.address",
        "sun.java2d.pipe.RenderBuffer.baseAddress",
        "sun.java2d.pipe.RenderBuffer.curAddress",
        "sun.java2d.pipe.RenderBuffer.endAddress",
        "sun.java2d.pipe.ShapeSpanIterator.pData",
        "sun.misc.NativeSignalHandler.handler",
        "sun.nio.ch.AbstractPollArrayWrapper.pollArrayAddress",
        "sun.nio.ch.EPollArrayWrapper.pollArrayAddress",
        "sun.nio.ch.EPollPoller.address",
        "sun.nio.ch.EPollPort.address",
        "sun.nio.ch.FileChannelImpl$Unmapper.address",
        "sun.nio.ch.IOVecWrapper.address",
        "sun.nio.ch.NativeObject.address",
        "sun.nio.ch.NativeObject.allocationAddress",
        "sun.nio.ch.NativeSocketAddress.address",
        "sun.nio.fs.Cancellable.pollingAddress",
        "sun.nio.fs.LinuxWatchService$Poller.address",
        "sun.nio.fs.NativeBuffer$Deallocator.address",
        "sun.nio.fs.NativeBuffer.address",
        "sun.security.jgss.wrapper.NativeGSSContext.pContext",
        "sun.security.pkcs11.P11KeyStore$THandle.handle",
        "sun.security.pkcs11.Secmod$TrustAttributes.handle",
        "sun.security.pkcs11.Secmod.nssHandle",
        "sun.security.pkcs11.wrapper.CK_MECHANISM.pHandle",
        "sun.security.pkcs11.wrapper.PKCS11.pNativeData",
        "sun.security.smartcardio.TerminalImpl.contextId"
    )));

    private static List<String> jdkClasses() throws IOException {
        if (System.getProperty("java.specification.version").startsWith("1.")) {
            try (JarFile runtime = new JarFile(System.getProperty("java.home") + "/lib/rt.jar")) {
                return runtime.stream().map(entry -> entry.getName()).filter(name -> name.endsWith(".class"))
                    .map(JdkNativeHandlesTest::className).collect(Collectors.toList());
            }
        }
        Path modules = FileSystems.getFileSystem(URI.create("jrt:/")).getPath("/modules");
        try (Stream<Path> files = Files.walk(modules)) {
            return files.filter(file -> file.toString().endsWith(".class") && file.getNameCount() > 3)
                // the name of the module is the second one
                .map(file -> className(file.subpath(2, file.getNameCount()).toString())).collect(Collectors.toList());
        }
    }

    private static String className(String file) {
        return file.substring(0, file.length() - ".class".length()).replace('/', '.');
    }

    private static Field[] fields(String className) {
        try {
            return Class.forName(className, false, ClassLoader.getSystemClassLoader()).getDeclaredFields();
        }
        catch (ClassNotFoundException | LinkageError | SecurityException e) {
            return new Field[0];
        }
    }

    private static boolean isKnown(Class<?> type) {
        TypeKinds kinds = JdkPlatform.current().typeKinds();
        return kinds.isUncopyable(type) || kinds.isImmutable(type) || kinds.isRuntime(type) || kinds.isDiscarded(type)
            || kinds.keepsNativeState(type) || kinds.isIteratorOfRebuilt(type);
    }

    @Test
    void handlesAreKnown() throws Exception {
        List<String> classes = jdkClasses();
        Assertions.assertTrue(classes.size() > 10_000, "classes of the JDK: " + classes.size());

        Set<String> found = new TreeSet<>();
        for (String name : classes) {
            if (SKIPPED_PACKAGES.stream().anyMatch(name::startsWith)) {
                continue;
            }
            for (Field field : fields(name)) {
                if (field.getType() == long.class && !Modifier.isStatic(field.getModifiers())
                    && HANDLE.matcher(field.getName()).matches() && !isKnown(field.getDeclaringClass())) {
                    found.add(name + "." + field.getName());
                }
            }
        }
        found.removeAll(REVIEWED);
        Assertions.assertEquals(Collections.emptySet(), found, "fields named like handles of native memory");
    }

}
