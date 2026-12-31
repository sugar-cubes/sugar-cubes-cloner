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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import io.github.sugarcubes.cloner.ToolsetMechanisms.Context;
import io.github.sugarcubes.cloner.ToolsetMechanisms.Mechanism;
import io.github.sugarcubes.cloner.fields.CompoundFieldAdapterFactory;
import io.github.sugarcubes.cloner.fields.NarcissusFieldAdapterImpl;
import io.github.sugarcubes.cloner.fields.ReflectionFieldAdapterImpl;
import io.github.sugarcubes.cloner.fields.UnsafeFieldAdapterImpl;
import io.github.sugarcubes.cloner.spi.FieldAdapterFactory;
import io.github.sugarcubes.cloner.unsafe.UnsafeBridge;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.Lazy;
import io.github.sugarcubes.cloner.util.NarcissusUtils;

/**
 * Mechanisms reading and writing fields ({@link FieldAccess}), for {@link ToolsetBuilder}.
 *
 * @author Maxim Butov
 */
final class FieldAccessMechanisms {

    private FieldAccessMechanisms() {
    }

    /**
     * Returns the mechanism of the variant.
     *
     * @param variant variant
     * @return mechanism
     */
    static Mechanism<FieldAdapterFactory> of(FieldAccess variant) {
        return new Mechanism<>(variant.name(), variant == FieldAccess.UNSAFE, context -> fieldAdapters(variant, context));
    }

    /**
     * Returns the default field access: reflection, {@code Unsafe} for the fields which reflection cannot access.
     *
     * @return mechanisms
     */
    static List<Mechanism<FieldAdapterFactory>> defaults() {
        List<Mechanism<FieldAdapterFactory>> list = new ArrayList<>();
        list.add(new Mechanism<>(FieldAccess.REFLECTION.name(),
            context -> ReflectionFieldAdapterImpl.factory(context.reflection)));
        list.add(new Mechanism<>(FieldAccess.UNSAFE.name() + " if reflection cannot access", true,
            context -> unsafeIfAvailable(context)));
        return list;
    }

    /**
     * Creates the field adapter factory of the mechanisms, tried in their order.
     *
     * @param mechanisms mechanisms
     * @param context context
     * @return factory
     * @throws IllegalArgumentException if there are no mechanisms
     */
    static FieldAdapterFactory factory(List<Mechanism<FieldAdapterFactory>> mechanisms, Context context) {
        Checks.illegalArg(mechanisms.isEmpty(), "No field access mechanisms.");
        List<FieldAdapterFactory> factories = ToolsetMechanisms.create(mechanisms, context);
        return factories.size() == 1 ? factories.get(0)
            : new CompoundFieldAdapterFactory(factories, context.platform.lowLevelAccess().checksFinalFieldMutation());
    }

    private static FieldAdapterFactory fieldAdapters(FieldAccess variant, Context context) {
        switch (variant) {
            case REFLECTION:
                return ReflectionFieldAdapterImpl.factory(context.reflection);
            case UNSAFE:
                return unsafe(withMemoryAccess(context.unsafe.get()), context);
            case VAR_HANDLE:
                return context.platform.lowLevelAccess().varHandleFieldAdapters()
                    .orElseThrow(() -> new ClonerException("VarHandle field access needs JDK 9+."));
            case NARCISSUS:
                if (!NarcissusUtils.isNarcissusAvailable()) {
                    throw new ClonerException("Narcissus is not available: put it on the classpath.");
                }
                return NarcissusFieldAdapterImpl.FACTORY;
            default:
                throw Checks.mustNotHappen();
        }
    }

    /**
     * Field read by the probe of {@code Unsafe} memory access.
     */
    private static final class MemoryAccessProbe {

        @SuppressWarnings("unused")
        int value;

    }

    /**
     * Checks that the JVM allows the memory access of {@code Unsafe}: since JDK 24 it may be denied by
     * {@code --sun-misc-unsafe-memory-access=deny}, a future JDK will deny it by default. On JDK 24+ the JVM warns
     * about the first use.
     */
    private static UnsafeBridge withMemoryAccess(UnsafeBridge unsafe) {
        try {
            unsafe.objectFieldOffset(MemoryAccessProbe.class.getDeclaredField("value"));
        }
        catch (NoSuchFieldException e) {
            throw Checks.mustNotHappen(e);
        }
        catch (UnsupportedOperationException e) {
            throw new ClonerException("The JVM denies the memory access of Unsafe (--sun-misc-unsafe-memory-access): "
                + "choose another field access.", e);
        }
        return unsafe;
    }

    private static FieldAdapterFactory unsafe(UnsafeBridge unsafe, Context context) {
        return UnsafeFieldAdapterImpl.factory(unsafe, context.platform.lowLevelAccess()::valueFieldAdapter);
    }

    /**
     * Unsafe field adapters created when first needed; if Unsafe is not available, the fields are left inaccessible.
     */
    private static FieldAdapterFactory unsafeIfAvailable(Context context) {
        Lazy<Optional<FieldAdapterFactory>> factory = new Lazy<>(() -> {
            try {
                return Optional.of(unsafe(context.unsafe.get(), context));
            }
            catch (ClonerException e) {
                // e.g. a runtime image without jdk.unsupported
                return Optional.empty();
            }
        });
        return field -> factory.get().flatMap(adapters -> adapters.newAdapter(field));
    }

}
