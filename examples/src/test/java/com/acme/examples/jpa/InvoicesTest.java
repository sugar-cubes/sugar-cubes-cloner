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
import java.util.function.Function;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceConfiguration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.sugarcubes.cloner.Cloners;

class InvoicesTest {

    private EntityManagerFactory factory;

    @BeforeEach
    void createDatabase() {
        factory = new PersistenceConfiguration("invoices")
            .managedClass(Customer.class)
            .managedClass(Invoice.class)
            .managedClass(InvoiceLine.class)
            .property(PersistenceConfiguration.JDBC_URL, "jdbc:h2:mem:invoices")
            .property(PersistenceConfiguration.SCHEMAGEN_DATABASE_ACTION, "drop-and-create")
            .createEntityManagerFactory();
    }

    @AfterEach
    void closeDatabase() {
        factory.close();
    }

    private <T> T inTransaction(Function<EntityManager, T> work) {
        EntityManager manager = factory.createEntityManager();
        try {
            manager.getTransaction().begin();
            T result = work.apply(manager);
            manager.getTransaction().commit();
            return result;
        }
        finally {
            manager.close();
        }
    }

    /**
     * Persists an invoice of two lines, returns it loaded with its lines and detached.
     */
    private Invoice loadedInvoice() {
        Long id = inTransaction(manager -> {
            Customer customer = new Customer("Acme");
            manager.persist(customer);
            Invoice invoice = new Invoice(customer, Instant.parse("2026-01-01T00:00:00Z"))
                .addLine("book", 2)
                .addLine("pen", 10);
            manager.persist(invoice);
            return invoice.getId();
        });
        return inTransaction(manager -> manager
            .createQuery("select i from Invoice i join fetch i.lines where i.id = :id", Invoice.class)
            .setParameter("id", id)
            .getSingleResult());
    }

    @Test
    void copyIsPersistedAsANewInvoiceWithNewLines() {
        Invoice invoice = loadedInvoice();
        Instant before = Instant.now();

        Invoice copy = Invoices.copyOf(invoice);
        inTransaction(manager -> {
            manager.persist(copy);
            return null;
        });

        Assertions.assertNotNull(copy.getId());
        Assertions.assertNotEquals(invoice.getId(), copy.getId());
        Assertions.assertFalse(copy.getIssuedAt().isBefore(before));
        Assertions.assertSame(invoice.getCustomer(), copy.getCustomer());
        Assertions.assertEquals(2, copy.getLines().size());
        for (InvoiceLine line : copy.getLines()) {
            Assertions.assertSame(copy, line.getInvoice());
            Assertions.assertTrue(invoice.getLines().stream().noneMatch(old -> old.getId().equals(line.getId())));
        }
        Invoice stored = inTransaction(manager -> manager
            .createQuery("select i from Invoice i join fetch i.lines where i.id = :id", Invoice.class)
            .setParameter("id", copy.getId())
            .getSingleResult());
        Assertions.assertEquals(invoice.getCustomer().getId(), stored.getCustomer().getId());
        Assertions.assertEquals(12, stored.getLines().stream().mapToInt(InvoiceLine::getQuantity).sum());
        Long invoices = inTransaction(manager -> manager
            .createQuery("select count(i) from Invoice i", Long.class).getSingleResult());
        Assertions.assertEquals(2L, invoices);
    }

    @Test
    void originalIsNotChanged() {
        Invoice invoice = loadedInvoice();

        Invoice copy = Invoices.copyOf(invoice);
        copy.getLines().get(0).setQuantity(5);

        Assertions.assertEquals(2, invoice.getLines().get(0).getQuantity());
        Assertions.assertNotNull(invoice.getId());
        Assertions.assertNotNull(invoice.getVersion());
    }

    /**
     * Why the copiers of the collections: a plain clone keeps the collection of Hibernate, which belongs to the
     * loaded entity. Without them the commit of the copy fails: "Collection with orphan delete enabled has modifier
     * owner".
     */
    @Test
    void plainCloneKeepsTheCollectionOfHibernate() {
        Invoice invoice = loadedInvoice();

        Invoice clone = Cloners.clone(invoice);

        Assertions.assertEquals("org.hibernate.collection.spi.PersistentBag", clone.getLines().getClass().getName());
    }

}
