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
package io.github.sugarcubes.cloner.agenttest;

import java.io.ObjectStreamClass;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Arrays;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import com.acme.model.Base;
import com.acme.model.Derived;
import com.acme.model.Line;
import com.acme.model.Order;
import com.acme.other.Unlisted;
import io.github.sugarcubes.cloner.Cloner;
import io.github.sugarcubes.cloner.Cloners;

/**
 * The agent adds copy constructors to the classes listed in the resources of the test, the cloner uses them. The engine
 * is given by the system property {@code engine}: {@code asm} with ASM on the classpath, {@code jvm} without it.
 */
class CopyConstructorAgentTest {

    @Test
    void engineOfTheRun() {
        boolean asm = isAvailable("org.objectweb.asm.ClassWriter");
        Assertions.assertEquals(System.getProperty("engine").equals("asm"), asm);
        if (!asm) {
            Assertions.assertTrue(isAvailable("java.lang.classfile.ClassFile"), "the ClassFile API of JDK 24+");
        }
    }

    @Test
    void listedClassesGetCopyConstructors() {
        for (Class<?> type : Arrays.asList(Base.class, Base.Primitives.class, Order.class, Line.class)) {
            Assertions.assertTrue(CopyConstructorChecks.hasCopyConstructor(type), type.getName());
        }
        // not listed, and listed but with a superclass without a copy constructor
        Assertions.assertFalse(CopyConstructorChecks.hasCopyConstructor(Unlisted.class));
        Assertions.assertFalse(CopyConstructorChecks.hasCopyConstructor(Derived.class));
        // the cloner and its build tools are not changed
        Assertions.assertFalse(CopyConstructorChecks.hasCopyConstructor(Cloners.class));
    }

    @Test
    void clonerUsesCopyConstructors() {
        Order order = new Order("o-1");
        order.getLines().add(new Line("tea"));
        order.getLines().add(order.getLines().get(0));
        int constructed = Base.constructed;

        Order clone = Cloners.clone(order);

        Assertions.assertEquals(constructed, Base.constructed);
        Assertions.assertNotSame(order, clone);
        Assertions.assertEquals("o-1", clone.getId());
        Assertions.assertEquals(1, clone.getVersion());
        Assertions.assertSame(clone, clone.getSelf());
        Assertions.assertNotSame(order.getLines(), clone.getLines());
        Assertions.assertEquals(2, clone.getLines().size());
        Assertions.assertNotSame(order.getLines().get(0), clone.getLines().get(0));
        Assertions.assertSame(clone.getLines().get(0), clone.getLines().get(1));
        Assertions.assertEquals("tea", clone.getLines().get(0).getProduct());
    }

    @Test
    void fieldsOfEveryType() {
        Base.Primitives original = new Base.Primitives(Arrays.asList("a", "b"));
        Cloner cloner = Cloners.builder().build();

        Base.Primitives clone = cloner.clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertEquals(original.toString(), clone.toString());
    }

    @Test
    void transientFieldsAreCopiedToo() {
        Line line = new Line("tea");
        line.setCached(7);

        Assertions.assertEquals(7, Cloners.clone(line).getCached());
    }

    @Test
    void serialVersionIsKept() throws Exception {
        URL classes = Line.class.getProtectionDomain().getCodeSource().getLocation();
        // a loader which does not see the cloner: the agent leaves its classes as they are
        try (URLClassLoader original = new URLClassLoader(new URL[] {classes}, null)) {
            Class<?> unchanged = original.loadClass(Line.class.getName());

            Assertions.assertFalse(CopyConstructorChecks.hasCopyConstructor(unchanged));
            Assertions.assertEquals(ObjectStreamClass.lookup(unchanged).getSerialVersionUID(),
                ObjectStreamClass.lookup(Line.class).getSerialVersionUID());
        }
    }

    private static boolean isAvailable(String className) {
        try {
            Class.forName(className, false, ClassLoader.getSystemClassLoader());
            return true;
        }
        catch (ClassNotFoundException e) {
            return false;
        }
    }

}
