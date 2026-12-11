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
package com.acme.sweeps.graph;
import io.github.sugarcubes.cloner.*;
// immutable Copyable: created from a copied value
public final class Val implements Copyable<Val> {
    public final int id; public final Object a;
    public Val(int id, Object a) { this.id = id; this.a = a; }
    @Override public Val copy(CopyContext context) {
        try {
            return context.register(new Val(id, context.copy(a)));
        }
        catch (Exception e) {
            if (dumpCycles && String.valueOf(e.getMessage()).contains("reference cycle")) dump(e);
            throw Val.<RuntimeException>sneaky(e);
        }
    }
    /** For the review: what the other threads do when a cycle is reported. */
    public static volatile boolean dumpCycles = Boolean.getBoolean("dumpCycles");
    static synchronized void dump(Exception e) {
        StringBuilder out = new StringBuilder("=== " + e.getMessage() + "\n    reported in " + Thread.currentThread().getName() + "\n");
        Thread.getAllStackTraces().forEach((thread, trace) -> {
            if (trace.length == 0 || !java.util.Arrays.toString(trace).contains("sugarcubes")) return;
            out.append("--- ").append(thread.getName()).append(thread == Thread.currentThread() ? " (reporting)" : "").append("\n");
            for (StackTraceElement element : trace) out.append("        ").append(element).append("\n");
        });
        try { java.nio.file.Files.write(java.nio.file.Paths.get("/tmp/review2/work/engine/stress/cycle-dump-" + System.nanoTime() + ".txt"), out.toString().getBytes()); }
        catch (java.io.IOException io) { throw new IllegalStateException(io); }
    }
    @SuppressWarnings("unchecked")
    static <E extends Throwable> E sneaky(Throwable e) throws E { throw (E) e; }
}
