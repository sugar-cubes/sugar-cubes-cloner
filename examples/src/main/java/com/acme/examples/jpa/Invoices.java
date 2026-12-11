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
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.function.Supplier;

import org.hibernate.collection.spi.PersistentBag;
import org.hibernate.collection.spi.PersistentList;
import org.hibernate.collection.spi.PersistentSet;

import io.github.sugarcubes.cloner.Cloner;
import io.github.sugarcubes.cloner.Cloners;
import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;

/**
 * Creates a new invoice from a loaded one ("issue again"): the copy and its lines are new entities, which the entity
 * manager persists, and refer to the same customer.
 *
 * <p>The invoice must be detached, with the associations which are copied initialized: a managed entity reaches the
 * session through its collections and lazy proxies.</p>
 */
public final class Invoices {

    /**
     * Built once and kept: cloners are thread safe.
     */
    private static final Cloner NEW_INVOICE = Cloners.builder()
        // new entities: no identifiers, no versions, issued now
        .fieldValue(Invoice.class, "id", () -> null)
        .fieldValue(Invoice.class, "version", () -> null)
        .fieldValue(Invoice.class, "issuedAt", Instant::now)
        .fieldValue(InvoiceLine.class, "id", () -> null)
        // another entity is referenced, not copied
        .typeAction(Customer.class, CopyAction.ORIGINAL)
        // the collections of Hibernate belong to the loaded entity: the copy gets collections of the JDK
        .copier(PersistentBag.class, new PlainCollectionCopier(ArrayList::new))
        .copier(PersistentList.class, new PlainCollectionCopier(ArrayList::new))
        .copier(PersistentSet.class, new PlainCollectionCopier(LinkedHashSet::new))
        .build();

    private Invoices() {
    }

    /**
     * Returns a new invoice with the lines of the given one, to be persisted.
     *
     * @param invoice detached invoice with its lines loaded
     * @return new invoice
     */
    public static Invoice copyOf(Invoice invoice) {
        return NEW_INVOICE.clone(invoice);
    }

    /**
     * Copies a collection of Hibernate into a collection of the JDK. Two phases: the collection is registered before
     * its elements are copied, as the elements refer back to its owner.
     */
    private static final class PlainCollectionCopier extends TwoPhaseObjectCopier<Collection<Object>> {

        private final Supplier<Collection<Object>> factory;

        PlainCollectionCopier(Supplier<Collection<Object>> factory) {
            this.factory = factory;
        }

        @Override
        public Collection<Object> allocate(Collection<Object> original) {
            return factory.get();
        }

        @Override
        public void deepCopy(Collection<Object> original, Collection<Object> clone, CopyContext context)
            throws Exception {
            for (Object element : original) {
                clone.add(context.copy(element));
            }
        }

    }

}
