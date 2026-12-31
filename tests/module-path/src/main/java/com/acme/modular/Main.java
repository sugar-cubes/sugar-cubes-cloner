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
package com.acme.modular;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import io.github.sugarcubes.cloner.Cloner;
import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.Cloners;
import io.github.sugarcubes.cloner.Toolset;
import io.github.sugarcubes.cloner.Toolsets;

import com.acme.model.Marked;
import com.acme.model.Marker;
import com.acme.model.Stamp;
import com.acme.model.Tag;
import com.acme.modular.exported.Point;
import com.acme.modular.exported.Receipt;
import com.acme.modular.open.Invoice;
import com.acme.modular.open.Line;
import com.acme.modular.open.Parcel;

/**
 * Clones the classes of the application and tells which optional modules the JVM resolved. The arguments are the
 * expected results, {@code name=value}: the program fails if a result differs.
 */
public final class Main {

    private Main() {
    }

    /**
     * Runs the checks.
     *
     * @param args expected results
     */
    public static void main(String[] args) {
        Map<String, String> results = new LinkedHashMap<>();
        results.put("jdk.unsupported", String.valueOf(isResolved("jdk.unsupported")));
        results.put("org.objectweb.asm", String.valueOf(isResolved("org.objectweb.asm")));
        com.acme.modular.open.Order open = new com.acme.modular.open.Order("o-1", "tea", "milk");
        results.put("open", check("open", () -> Cloners.clone(open).isCopyOf(open)));
        results.put("agent", String.valueOf(hasCopyConstructor(com.acme.modular.open.Order.class)));
        Line line = new Line("tea", 2);
        results.put("open.noArgs", check("open.noArgs", () -> Cloners.clone(line).isCopyOf(line)));
        com.acme.modular.closed.Order closed = new com.acme.modular.closed.Order("o-2", "sugar");
        results.put("closed", check("closed", () -> Cloners.clone(closed).isCopyOf(closed)));
        Point point = new Point(1, new ArrayList<>(List.of("a")));
        results.put("exported.record", check("exported.record", () -> Cloners.clone(point).isCopyOf(point)));
        Invoice invoice = new Invoice("i-1", "tea", "milk");
        results.put("open.copyConstructor", check("open.copyConstructor", () -> hasCopyConstructor(Invoice.class)
            && Cloners.clone(invoice).isCopyOf(invoice)));
        Receipt receipt = new Receipt("r-1", "tea");
        results.put("exported.copyConstructor", checkReceipt(receipt, "exported.copyConstructor", Toolsets::defaults));
        // they do not open the package: the fields are copied as if there were no copy constructor
        results.put("exported.copyConstructor.unsafe",
            checkReceipt(receipt, "exported.copyConstructor.unsafe", Toolsets::unsafe));
        results.put("exported.copyConstructor.conservative",
            checkReceipt(receipt, "exported.copyConstructor.conservative", Toolsets::conservative));
        // before the generated copiers, which make the module of the model read the cloner too
        Stamp stamp = new Stamp("a", "b");
        results.put("model.copyConstructor", check("model.copyConstructor", () -> hasCopyConstructor(Stamp.class)
            && Cloners.clone(stamp).isCopyOf(stamp)));
        results.put("model.agent", String.valueOf(hasCopyConstructor(Tag.class)));
        Tag tag = new Tag("c");
        results.put("model", check("model", () -> Cloners.clone(tag).isCopyOf(tag)));
        results.put("model.reads", String.valueOf(Stamp.class.getModule().canRead(Cloner.class.getModule())));
        results.put("open.generated", String.valueOf(isCopiedByGeneratedCopier(new Parcel())));
        results.put("model.generated", String.valueOf(isCopiedByGeneratedCopier(new Marked())));
        System.out.println(Toolsets.defaults());
        results.forEach((name, value) -> System.out.println(name + "=" + value));
        for (String arg : args) {
            String name = arg.substring(0, arg.indexOf('='));
            String expected = arg.substring(arg.indexOf('=') + 1);
            if (!expected.equals(results.get(name))) {
                throw new IllegalStateException(String.format("%s: expected %s, got %s", name, expected,
                    results.get(name)));
            }
        }
    }

    private static String checkReceipt(Receipt receipt, String name, Supplier<Toolset> toolset) {
        return check(name, () -> hasCopyConstructor(Receipt.class)
            && Cloners.builder().toolset(toolset.get()).build().clone(receipt).isCopyOf(receipt));
    }

    /**
     * Returns the result of the check, {@code fails} if the cloner cannot clone.
     */
    private static String check(String name, BooleanSupplier check) {
        try {
            return String.valueOf(check.getAsBoolean());
        }
        catch (ClonerException e) {
            System.out.println(name + ": " + e.getMessage());
            return "fails";
        }
    }

    /**
     * Tells whether the build tools or the agent have added a copy constructor to the class and to its superclass.
     */
    private static boolean hasCopyConstructor(Class<?> type) {
        for (Class<?> declaring = type; declaring != Object.class; declaring = declaring.getSuperclass()) {
            if (Arrays.stream(declaring.getDeclaredConstructors()).noneMatch(constructor -> constructor.isSynthetic()
                && constructor.getParameterTypes()[0].getName().matches(".*\\.[$]?CopyConstructor"))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Tells whether the fields of the object, which holds a marker, are copied by a copier generated for its class:
     * a hidden class in the nest of the class, a subclass of the generated copiers of the cloner.
     */
    private static boolean isCopiedByGeneratedCopier(Object holder) {
        boolean[] generated = new boolean[1];
        Cloner cloner = Cloners.builder()
            .copier(Marker.class, (original, context) -> {
                generated[0] = StackWalker.getInstance(Set.of(StackWalker.Option.RETAIN_CLASS_REFERENCE,
                    StackWalker.Option.SHOW_HIDDEN_FRAMES))
                    .walk(frames -> frames.anyMatch(frame -> isGeneratedCopier(frame.getDeclaringClass())));
                return context.register(new Marker());
            })
            .build();
        cloner.clone(holder);
        return generated[0];
    }

    private static boolean isGeneratedCopier(Class<?> type) {
        Class<?> superclass = type.getSuperclass();
        return type.isHidden() && superclass != null && "GeneratedFieldsCopier".equals(superclass.getSimpleName());
    }

    private static boolean isResolved(String module) {
        return ModuleLayer.boot().findModule(module).isPresent();
    }

}
