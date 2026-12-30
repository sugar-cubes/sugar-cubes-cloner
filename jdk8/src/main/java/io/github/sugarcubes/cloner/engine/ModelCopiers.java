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
package io.github.sugarcubes.cloner.engine;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.IdentityHashMap;
import java.util.Optional;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.CopyPolicy;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.Toolset;
import io.github.sugarcubes.cloner.UncopyableObjectException;
import io.github.sugarcubes.cloner.generation.CopyConstructors;
import io.github.sugarcubes.cloner.platform.JdkPlatform;
import io.github.sugarcubes.cloner.platform.LowLevelAccess;
import io.github.sugarcubes.cloner.spi.ContainerModel;
import io.github.sugarcubes.cloner.spi.ValuesModel;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;
import io.github.sugarcubes.cloner.util.TypeCache;

/**
 * Copiers of the types by their low-level models: the copy constructor added by the build tools, the values, the
 * container or the fields of an object; the values captured by a lambda.
 *
 * @author Maxim Butov
 */
final class ModelCopiers {

    /**
     * Records appeared in Java 16.
     */
    private static final String RECORD = "java.lang.Record";

    private final Toolset toolset;

    private final CopyPolicy<Field> fieldPolicy;

    /**
     * Values of fields, which have priority over the field policy.
     */
    private final FieldValues fieldValues;

    /**
     * Whether copy constructors added by the build tools are used.
     */
    private final boolean copyConstructors;

    private final FieldsCopiers fieldsCopiers;

    /**
     * Copier of the counters of modifications of rebuilt containers, by the field access of the toolset.
     */
    private final ModCounts modCounts;

    /**
     * Creates the copiers.
     *
     * @param toolset low-level tools
     * @param fieldPolicy field policy
     * @param fieldValues values of fields, which have priority over the field policy
     * @param copyConstructors whether copy constructors added by the build tools are used
     * @param fieldsCopiers copiers by fields
     * @param caches where the copiers of the counters of modifications are cached
     */
    ModelCopiers(Toolset toolset, CopyPolicy<Field> fieldPolicy, FieldValues fieldValues, boolean copyConstructors,
        FieldsCopiers fieldsCopiers, TypeCache.Kind caches) {
        this.toolset = toolset;
        this.fieldPolicy = fieldPolicy;
        this.fieldValues = fieldValues;
        this.copyConstructors = copyConstructors;
        this.fieldsCopiers = fieldsCopiers;
        this.modCounts = new ModCounts(toolset.getFieldAdapterFactory(), caches);
    }

    /**
     * Returns the copier by the model of the type: the copy constructor (not in shallow mode), the values, the
     * container, the fields.
     *
     * @param type object type
     * @param shallow shallow mode
     * @return copier
     */
    ObjectCopier<?> find(Class<?> type, boolean shallow) {
        Optional<ObjectCopier<?>> constructor = shallow ? Optional.empty() : constructorCopier(type);
        if (constructor.isPresent()) {
            return constructor.get();
        }
        Optional<? extends ValuesModel<?>> values =
            JdkPlatform.current().typeModels().valuesModel(type, toolset.getReflection());
        if (values.isPresent()) {
            return valuesCopier(values.get(), type, shallow);
        }
        Optional<? extends ContainerModel<?>> container = JdkPlatform.current().typeModels().containerModel(type);
        if (container.isPresent()) {
            return containerCopier(container.get(), type, shallow);
        }
        Optional<? extends ContainerModel<?>> inherited = shallow ? Optional.empty() : hashTableOfSuperclass(type);
        if (inherited.isPresent()) {
            return HashContainerCopier.ofSubclass(fieldsCopiers.lazy(type, false), inherited.get());
        }
        return fieldsCopiers.get(type, shallow);
    }

    private static boolean isRecord(Class<?> type) {
        Class<?> superclass = type.getSuperclass();
        return superclass != null && RECORD.equals(superclass.getName());
    }

    /**
     * Returns the model of the closest superclass which is a container of the JDK, if it is a hash table: a subclass
     * copied by its fields keeps the positions of the original keys, which a key hashed by identity does not keep. An
     * {@link IdentityHashMap} is such a table for every key, though the hash codes of its copied keys are known at
     * once ({@link ContainerModel#hashesKeys()} is {@code false} for it).
     */
    private static Optional<? extends ContainerModel<?>> hashTableOfSuperclass(Class<?> type) {
        for (Class<?> superclass = type.getSuperclass(); superclass != null; superclass = superclass.getSuperclass()) {
            Optional<? extends ContainerModel<?>> model = JdkPlatform.current().typeModels().containerModel(superclass);
            if (model.isPresent()) {
                return model.get().hashesKeys() || superclass == IdentityHashMap.class ? model : Optional.empty();
            }
        }
        return Optional.empty();
    }

    /**
     * Returns the copier of instances of a hidden class: shared if they have no state (e.g. lambdas capturing
     * nothing), created by the constructor from copied values if they are capturing lambdas, otherwise they cannot be
     * copied.
     *
     * @param type hidden class
     * @param shallow shallow mode
     * @return copier, an {@link UncopyableCopier} if the instances cannot be copied
     */
    ObjectCopier<?> hidden(Class<?> type, boolean shallow) {
        if (!LambdaValuesModel.hasState(type)) {
            return ObjectCopier.NOOP;
        }
        Optional<? extends LambdaValuesModel<?>> model;
        try {
            model = LambdaValuesModel.of(type, toolset.getReflection());
        }
        catch (ClonerException e) {
            return new UncopyableCopier(() -> new UncopyableObjectException(type, "the lambda captures values, which "
                + "cannot be read, open the package of the lambda to the cloner or use a toolset with module opening",
                e));
        }
        if (!model.isPresent()) {
            return new UncopyableCopier(() -> new UncopyableObjectException(type, "instances of hidden classes with "
                + "state are not copied", null));
        }
        return new ValuesCopier<>(model.get(), fieldPolicy, fieldValues, shallow);
    }

    /**
     * Creates objects from values; collections which hash their keys are copied by fields if hash codes of the copied
     * keys are not known at once.
     */
    private <T> ObjectCopier<T> valuesCopier(ValuesModel<T> model, Class<?> type, boolean shallow) {
        if (!model.hashesKeys()) {
            return new ValuesCopier<>(model, fieldPolicy, fieldValues, shallow);
        }
        return new HashValuesCopier<>(model, fieldsCopiers.lazy(type, shallow), fieldsCopiers.lazy(type, true), shallow);
    }

    /**
     * Rebuilds containers which do not hash their keys, copies by fields and checks containers which hash them.
     */
    private <T> ObjectCopier<T> containerCopier(ContainerModel<T> model, Class<?> type, boolean shallow) {
        if (!model.hashesKeys()) {
            return new ContainerCopier<>(model, shallow, modCounts);
        }
        return new HashContainerCopier<>(fieldsCopiers.lazy(type, shallow), model, shallow, modCounts);
    }

    /**
     * Copier by the copy constructor added by the build tools, if the class and its superclasses have them, they copy
     * all the fields which the classes declare now, and the field policy copies all fields by default. Not for a
     * record, which older build tools gave a copy constructor: a record is created by its canonical constructor, and
     * its fields cannot be written later, as a copy constructor needs in a reference cycle. Not for a class of a module
     * which does not read the cloner, if the edge cannot be added (see {@link LowLevelAccess#export}), or whose
     * package is closed to the toolset.
     */
    private Optional<ObjectCopier<?>> constructorCopier(Class<?> type) {
        if (!copyConstructors || isRecord(type)) {
            return Optional.empty();
        }
        Optional<? extends Constructor<?>> constructor = CopyConstructors.findCallable(type);
        if (!constructor.isPresent() || !copiesAllFieldsByDefault(type)) {
            return Optional.empty();
        }
        // the copy constructors call the class of the cloner, which its module exports to nobody; their module may not
        // read the cloner, and without the edge the fields are copied as if they had no copy constructors
        LowLevelAccess lowLevelAccess = JdkPlatform.current().lowLevelAccess();
        for (Class<?> declaring = type; declaring != Object.class; declaring = declaring.getSuperclass()) {
            if (!lowLevelAccess.export(CopyConstructors.class, declaring, toolset.usesUnsafeMemoryAccess())) {
                return Optional.empty();
            }
        }
        return toolset.getReflection().tryMakeAccessible(constructor.get()).map(ModelCopiers::constructorCopier);
    }

    private static ObjectCopier<?> constructorCopier(Constructor<?> accessible) {
        MethodHandle handle = ClonerExceptionUtils.replaceException(() -> MethodHandles.lookup()
            .unreflectConstructor(accessible)
            .asType(MethodType.methodType(Object.class, CopyConstructors.class, Object.class, CopyContext.class)));
        return new ConstructorCopier<>(handle);
    }

    private boolean copiesAllFieldsByDefault(Class<?> type) {
        for (Class<?> declaring = type; declaring != null; declaring = declaring.getSuperclass()) {
            if (!copiesDeclaredFieldsByDefault(declaring)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Tells whether the field policy copies the instance fields declared by the class by default, and its copy
     * constructor, if any, copies all of them.
     */
    private boolean copiesDeclaredFieldsByDefault(Class<?> declaring) {
        int instanceFields = 0;
        Field copiedCount = null;
        for (Field field : declaring.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                copiedCount = CopyConstructors.FIELD_COUNT.equals(field.getName()) ? field : copiedCount;
            }
            else if (fieldPolicy.getAction(field) != CopyAction.DEFAULT || fieldValues.valueOf(field) != null) {
                return false;
            }
            else {
                instanceFields++;
            }
        }
        return copiedCount == null || isCount(copiedCount, instanceFields);
    }

    /**
     * Tells whether the copy constructor copies as many fields as the class declares, see
     * {@link CopyConstructors#FIELD_COUNT}: a field added after the build tools, e.g. by another agent, would not be
     * copied. A count which the toolset cannot read is trusted.
     */
    private boolean isCount(Field copiedCount, int instanceFields) {
        return toolset.getReflection().tryMakeAccessible(copiedCount)
            .map(field -> ClonerExceptionUtils.replaceException(() -> field.getInt(null)) == instanceFields)
            .orElse(true);
    }

}
