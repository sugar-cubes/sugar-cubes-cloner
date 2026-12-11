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
package com.acme.examples.jpa;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Version;

/**
 * An invoice with its lines, which refer back to it.
 */
@Entity
public class Invoice {

    @Id
    @GeneratedValue
    private Long id;

    @Version
    private Long version;

    private Instant issuedAt;

    @ManyToOne
    private Customer customer;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<InvoiceLine> lines = new ArrayList<>();

    protected Invoice() {
    }

    public Invoice(Customer customer, Instant issuedAt) {
        this.customer = customer;
        this.issuedAt = issuedAt;
    }

    /**
     * Adds a line to the invoice.
     *
     * @param product product
     * @param quantity quantity
     * @return this invoice
     */
    public Invoice addLine(String product, int quantity) {
        lines.add(new InvoiceLine(this, product, quantity));
        return this;
    }

    public Long getId() {
        return id;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getIssuedAt() {
        return issuedAt;
    }

    public Customer getCustomer() {
        return customer;
    }

    public List<InvoiceLine> getLines() {
        return lines;
    }

}
