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
package io.github.sugarcubes.cloner.tools.samples;

import java.io.Serializable;

/**
 * A common mistake: {@code serialVersionUID} is not static, so serialization ignores it and computes the serial
 * version. The enhancement cannot keep that version by its own field {@code serialVersionUID} and skips the class.
 */
@SuppressWarnings("serial")
public class InstanceSerialVersion implements Serializable {

    private final long serialVersionUID = 1L;

}
