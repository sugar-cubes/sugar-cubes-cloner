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
package io.github.sugarcubes.cloner.tools.processor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.Element;
import javax.lang.model.element.TypeElement;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TaskEvent;
import com.sun.source.util.TaskListener;
import com.sun.source.util.TreePath;
import com.sun.source.util.Trees;

/**
 * Listener of the javac task which collects the types of the compiled sources. The rounds of the annotation processing
 * may hide them from the processor: javac does not ask it in a round whose annotations are all claimed by the
 * processors before it, e.g. by Lombok. Javac enters the sources again for every round, for the last one too.
 *
 * @author Maxim Butov
 */
final class CompiledTypes implements TaskListener {

    private final JavacTask task;

    /**
     * Sources entered since the last call of {@link #addTo(ElementsHierarchy)}, not longer: javac frees the trees of
     * the classes it has written.
     */
    private final List<CompilationUnitTree> entered = new ArrayList<>();

    private CompiledTypes(JavacTask task) {
        this.task = task;
    }

    /**
     * Creates the listener and adds it to the javac task of the environment.
     *
     * @param environment processing environment
     * @return listener or empty if the compiler is not javac
     */
    static Optional<CompiledTypes> start(ProcessingEnvironment environment) {
        return JavacTasks.of(environment).map(task -> {
            CompiledTypes types = new CompiledTypes(task);
            task.addTaskListener(types);
            return types;
        });
    }

    @Override
    public void started(TaskEvent event) {
    }

    @Override
    public void finished(TaskEvent event) {
        // the types are not asked now: javac may be in the middle of completing them
        if (event.getKind() == TaskEvent.Kind.ENTER && event.getCompilationUnit() != null) {
            entered.add(event.getCompilationUnit());
        }
    }

    /**
     * Adds the types of the sources entered since the last call to the hierarchy.
     *
     * @param hierarchy hierarchy of the compilation
     */
    void addTo(ElementsHierarchy hierarchy) {
        if (entered.isEmpty()) {
            return;
        }
        Trees trees = Trees.instance(task);
        for (CompilationUnitTree unit : entered) {
            TreePath path = new TreePath(unit);
            for (Tree declaration : unit.getTypeDecls()) {
                Element element = trees.getElement(new TreePath(path, declaration));
                if (element instanceof TypeElement) {
                    hierarchy.addLocal((TypeElement) element);
                }
            }
        }
        entered.clear();
    }

}
