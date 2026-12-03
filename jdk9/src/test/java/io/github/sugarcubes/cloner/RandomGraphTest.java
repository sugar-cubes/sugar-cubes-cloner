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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Random graphs on JDK 9 with the field access by var handles, no ASM: copiers are not generated.
 */
class RandomGraphTest extends AbstractRandomGraphTests {

    @Override
    protected Map<String, Supplier<Toolset>> toolsets() {
        Map<String, Supplier<Toolset>> toolsets = new LinkedHashMap<>();
        toolsets.put("defaults", Toolsets::defaults);
        toolsets.put("conservative", Toolsets::conservative);
        toolsets.put("reflection", Toolsets::reflection);
        toolsets.put("unsafe", Toolsets::unsafe);
        toolsets.put("var handles", () -> Toolsets.builder().fieldAccess(FieldAccess.VAR_HANDLE).build());
        return toolsets;
    }

}
