/*
 * Copyright 2000-2009 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.intellij.java.debugger.impl.ui.breakpoints;

import com.intellij.java.debugger.impl.classFilter.UnifiedClassFilterEditor;
import com.intellij.java.debugger.localize.JavaDebuggerLocalize;
import com.intellij.java.debugger.ui.classFilter.ClassFilter;
import consulo.disposer.Disposable;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Length;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * @author Jeka
 */
public class EditClassFiltersDialog extends DialogDescriptor {
    public record Result(ClassFilter[] filters, ClassFilter[] exclusionFilters) {
    }

    private final Project myProject;
    private final UnifiedClassFilterEditor myClassFilterEditor;
    private final UnifiedClassFilterEditor myClassExclusionFilterEditor;

    /**
     * @param chooserFilter the classes which are offered when a class is chosen
     */
    @RequiredUIAccess
    public EditClassFiltersDialog(
        Project project,
        com.intellij.java.language.util.@Nullable ClassFilter chooserFilter,
        ClassFilter[] filters,
        ClassFilter[] exclusionFilters
    ) {
        super(JavaDebuggerLocalize.classFiltersDialogTitle());
        myProject = project;
        myClassFilterEditor = new UnifiedClassFilterEditor(project, chooserFilter);
        myClassFilterEditor.setFilters(filters);
        myClassExclusionFilterEditor = new UnifiedClassFilterEditor(project, chooserFilter);
        myClassExclusionFilterEditor.setFilters(exclusionFilters);
    }

    @Override
    @RequiredUIAccess
    public Component createCenterComponent(Disposable uiDisposable) {
        TwoComponentSplitLayout layout = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);
        layout.setProportion(50);
        layout.setFirstComponent(LabeledLayout.create(
            JavaDebuggerLocalize.classFiltersDialogInclusionFiltersGroup(),
            myClassFilterEditor.getComponent()
        ));
        layout.setSecondComponent(LabeledLayout.create(
            JavaDebuggerLocalize.classFiltersDialogExclusionFiltersGroup(),
            myClassExclusionFilterEditor.getComponent()
        ));
        return layout;
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return new WidthAndHeight(Length.ofPixel(800), Length.ofPixel(300));
    }

    @Override
    public String getDimensionServiceKey() {
        return "#com.intellij.debugger.ui.breakpoints.EditClassFiltersDialog";
    }

    @Override
    public String getHelpId() {
        return "reference.viewBreakpoints.classFilters";
    }

    /**
     * @return the edited filters, the result fails when the dialog is cancelled
     */
    @RequiredUIAccess
    public CompletableFuture<Result> showAsync(Component parent) {
        return myProject.getApplication().getInstance(DialogService.class).build(parent, this).showAsync().thenApply(value -> {
            myClassFilterEditor.stopEditing();
            myClassExclusionFilterEditor.stopEditing();
            return new Result(myClassFilterEditor.getFilters(), myClassExclusionFilterEditor.getFilters());
        });
    }
}
