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
/**
 * Java Reflection Cloner library module. See {@link io.github.sugarcubes.cloner} package description.
 *
 * @see io.github.sugarcubes.cloner
 *
 * @author Maxim Butov
 */
module io.github.sugarcubes.cloner {

    exports io.github.sugarcubes.cloner;
    exports io.github.sugarcubes.cloner.spi;

    // the JVM calls the agent when the cloner is a module of the application
    exports io.github.sugarcubes.cloner.agent to java.instrument;

    requires static java.instrument;
    requires static jdk.unsupported;

    requires static io.github.toolfactory.narcissus;
    requires static org.objectweb.asm;

}
