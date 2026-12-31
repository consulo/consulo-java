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
package com.intellij.java.impl.javadoc.actions;

import com.intellij.java.impl.javadoc.JavadocConfigurable;
import com.intellij.java.impl.javadoc.JavadocGenerationManager;
import consulo.annotation.component.ActionImpl;
import consulo.annotation.component.ActionParentRef;
import consulo.annotation.component.ActionRef;
import consulo.annotation.component.ActionRefAnchor;
import consulo.disposer.Disposable;
import consulo.java.language.localize.JavadocLocalize;
import consulo.java.localize.JavaLocalize;
import consulo.language.editor.impl.action.BaseAnalysisAction;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.editor.ui.scope.BaseAnalysisActionDialog;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.VerticalLayout;

@ActionImpl(
    id = "GenerateJavadoc",
    parents = @ActionParentRef(
        value = @ActionRef(id = "ToolsBasicGroup"),
        anchor = ActionRefAnchor.AFTER,
        relatedToAction = @ActionRef(id = "SaveFileAsTemplate")
    )
)
public final class GenerateJavadocAction extends BaseAnalysisAction {
    private JavadocConfigurable myConfigurable;

    public GenerateJavadocAction() {
        super(
            JavaLocalize.actionGenerateJavadocText(),
            JavaLocalize.actionGenerateJavadocDescription(),
            JavadocLocalize.javadocGenerateTitle(),
            JavadocLocalize.javadocGenerateTitle()
        );
    }

    @Override
    @RequiredUIAccess
    protected void analyze(Project project, AnalysisScope scope) {
        myConfigurable.apply();
        JavadocGenerationManager.getInstance(project).generateJavadoc(scope);
        dispose();
    }

    @RequiredUIAccess
    @Override
    protected void extendMainLayout(BaseAnalysisActionDialog dialog, VerticalLayout layout, Project project, Disposable uiDisposable) {
        myConfigurable = new JavadocConfigurable(JavadocGenerationManager.getInstance(project).getConfiguration());
        Component component = myConfigurable.createUIComponent(uiDisposable);
        myConfigurable.reset();
        myConfigurable.getOutputDirField().addValueListener(event -> updateAvailability(dialog));
        updateAvailability(dialog);

        layout.add(component);
    }

    @RequiredUIAccess
    private void updateAvailability(BaseAnalysisActionDialog dialog) {
        dialog.setOKActionEnabled(!myConfigurable.getOutputDir().isEmpty());
    }

    @Override
    @RequiredUIAccess
    protected void canceled() {
        super.canceled();
        dispose();
    }

    @RequiredUIAccess
    private void dispose() {
        if (myConfigurable != null) {
            myConfigurable.disposeUIResources();
            myConfigurable = null;
        }
    }

    @Override
    protected String getHelpTopic() {
        return "reference.dialogs.generate.javadoc";
    }
}
