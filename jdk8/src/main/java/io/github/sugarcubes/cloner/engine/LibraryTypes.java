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
package io.github.sugarcubes.cloner.engine;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import io.github.sugarcubes.cloner.Cloner;
import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.CopyPolicy;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.Toolset;
import io.github.sugarcubes.cloner.platform.JdkPlatform;
import io.github.sugarcubes.cloner.spi.ContainerModel;
import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.spi.FieldAdapterFactory;
import io.github.sugarcubes.cloner.spi.InstanceAllocator;
import io.github.sugarcubes.cloner.spi.InstanceAllocatorFactory;
import io.github.sugarcubes.cloner.spi.Reflection;
import io.github.sugarcubes.cloner.spi.ValuesModel;
import io.github.sugarcubes.cloner.util.ClassUtils;

/**
 * Types of the cloner itself and of logging libraries, whose instances are shared.
 *
 * <p>The objects of the cloner: cloners, toolsets, copiers, policies, copy contexts and the mechanisms of the
 * toolsets. A graph may reach them, e.g. through a service which keeps a cloner; they are thread safe and keep no
 * state of the copied objects, a copy would be the same cloner with copies of its caches. A cloner copying a graph
 * with itself would copy its caches while it fills them.</p>
 *
 * <p>Loggers of the JDK ({@code java.util.logging}, {@code System.Logger}), SLF4J, Log4j, Commons Logging and JBoss
 * Logging, recognized by names, so the cloner depends neither on the libraries nor on the module {@code java.logging}:
 * a logger is a name in the configuration of the logging, a copy would not be configured.</p>
 *
 * @author Maxim Butov
 */
final class LibraryTypes {

    private static final List<Class<?>> CLONER_TYPES = Collections.unmodifiableList(Arrays.asList(
        Cloner.class, Toolset.class, ObjectCopier.class, CopyPolicy.class, CopyContext.class, CopierProvider.class,
        JdkPlatform.class, Reflection.class, InstanceAllocatorFactory.class, InstanceAllocator.class,
        FieldAdapterFactory.class, FieldAdapter.class, ContainerModel.class, ValuesModel.class
    ));

    private static final List<String> LOGGER_TYPES = Collections.unmodifiableList(Arrays.asList(
        "java.util.logging.Logger",
        "java.lang.System$Logger",
        "org.slf4j.Logger",
        "org.apache.logging.log4j.Logger",
        // Log4j 1, whose Logger extends Category
        "org.apache.log4j.Category",
        "org.apache.commons.logging.Log",
        "org.jboss.logging.BasicLogger"
    ));

    private static final ClassValue<Boolean> SHARED = new ClassValue<Boolean>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return CLONER_TYPES.stream().anyMatch(clonerType -> clonerType.isAssignableFrom(type))
                || LOGGER_TYPES.stream().anyMatch(loggerType -> ClassUtils.isSubtype(type, loggerType));
        }
    };

    private LibraryTypes() {
    }

    /**
     * Tells whether instances of the class are shared: objects of the cloner, loggers.
     *
     * @param type class
     * @return {@code true} for a shared class
     */
    static boolean isShared(Class<?> type) {
        return SHARED.get(type);
    }

}
