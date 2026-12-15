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
package io.github.sugarcubes.cloner;

import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * A class one of whose constructors has a parameter of a class which is absent at run time, an optional dependency:
 * its constructors cannot be listed, and it is copied by its fields.
 */
class MissingParameterTypeTest {

    /**
     * The optional dependency, which the class loader of the test refuses.
     */
    public static final class OptionalDependency {
    }

    /**
     * Has a constructor which takes the optional dependency.
     */
    public static final class Settings {

        public String name = "settings";

        public Settings() {
        }

        public Settings(OptionalDependency dependency) {
            this.name = String.valueOf(dependency);
        }

        public static Object create() {
            return new Settings();
        }

    }

    /**
     * Loads {@link Settings} itself and refuses {@link OptionalDependency}.
     */
    static final class WithoutDependency extends ClassLoader {

        WithoutDependency() {
            super(MissingParameterTypeTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.equals(OptionalDependency.class.getName())) {
                throw new ClassNotFoundException(name);
            }
            if (!name.equals(Settings.class.getName())) {
                return super.loadClass(name, resolve);
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded != null) {
                    return loaded;
                }
                try (InputStream in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                    byte[] bytes = in.readAllBytes();
                    return defineClass(name, bytes, 0, bytes.length);
                }
                catch (IOException e) {
                    throw new ClassNotFoundException(name, e);
                }
            }
        }

    }

    @Test
    void classWithAConstructorOfAnAbsentParameterTypeIsCopiedByItsFields() throws Throwable {
        Class<?> type = new WithoutDependency().loadClass(Settings.class.getName());
        Object original = MethodHandles.publicLookup()
            .findStatic(type, "create", MethodType.methodType(Object.class)).invoke();
        Assertions.assertThrows(NoClassDefFoundError.class, type::getDeclaredConstructors);

        Object clone = Cloners.clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertSame(type, clone.getClass());
        Assertions.assertEquals("settings", type.getField("name").get(clone));
    }

}
