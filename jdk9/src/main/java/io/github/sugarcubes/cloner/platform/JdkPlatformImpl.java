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

/**
 * Platform of JDK 9+, chosen by the multi-release jar: modules, immutable collections, {@code jdk.internal.misc.Unsafe}.
 *
 * @author Maxim Butov
 */
final class JdkPlatformImpl extends AbstractJdkPlatform {

    JdkPlatformImpl() {
        super(new TypeKinds9(), new TypeModels9(), new LowLevelAccess9(), new ClassDefiner8(), new StoreFence9());
    }

}
