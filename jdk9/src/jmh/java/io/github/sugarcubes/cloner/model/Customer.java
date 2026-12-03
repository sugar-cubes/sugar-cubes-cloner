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
package io.github.sugarcubes.cloner.model;

import java.io.Serializable;

public class Customer implements Serializable {

    private final long id;
    private String name;
    private String email;
    private boolean vip;
    private Address address;

    public Customer(long id, String name, String email, boolean vip, Address address) {
        this.id = id;
        this.name = name;
        this.email = email;
        this.vip = vip;
        this.address = address;
    }

}
