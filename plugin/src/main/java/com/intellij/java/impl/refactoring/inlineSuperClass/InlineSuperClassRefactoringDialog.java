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

/*
 * User: anna
 * Date: 27-Aug-2008
 */
package com.intellij.java.impl.refactoring.inlineSuperClass;

import com.intellij.java.impl.refactoring.JavaRefactoringSettings;
import com.intellij.java.language.psi.PsiClass;
import consulo.language.editor.refactoring.inline.InlineOptionsDialog;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.ui.util.DocCommentPanel;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.VerticalLayout;
import org.jspecify.annotations.Nullable;

public class InlineSuperClassRefactoringDialog extends InlineOptionsDialog {
    private final PsiClass mySuperClass;
    private final @Nullable PsiClass myCurrentInheritor;
    private final PsiClass[] myTargetClasses;
    private @Nullable DocCommentPanel myDocPanel;

    protected InlineSuperClassRefactoringDialog(
        Project project,
        PsiClass superClass,
        @Nullable PsiClass currentInheritor,
        PsiClass... targetClasses
    ) {
        super(project, superClass, InlineSuperClassRefactoringHandler.REFACTORING_NAME);
        mySuperClass = superClass;
        myCurrentInheritor = currentInheritor;
        myInvokedOnReference = currentInheritor != null;
        myTargetClasses = targetClasses;
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        JavaRefactoringSettings settings = JavaRefactoringSettings.getInstance();
        if (isInlineChoiceEnabled()) {
            settings.INLINE_SUPER_CLASS_THIS = isInlineThisOnly();
        }
        DocCommentPanel docPanel = myDocPanel;
        int docPolicy = docPanel != null ? docPanel.getPolicy() : settings.PULL_UP_MEMBERS_JAVADOC;
        invokeRefactoring(new InlineSuperClassRefactoringProcessor(
            getProject(),
            isInlineThisOnly() ? myCurrentInheritor : null,
            mySuperClass,
            docPolicy,
            myTargetClasses
        ));
    }

    @Override
    @RequiredUIAccess
    protected VerticalLayout createCenterUIComponent() {
        VerticalLayout layout = VerticalLayout.create();

        DocCommentPanel docPanel = new DocCommentPanel(LocalizeValue.localizeTODO("JavaDoc for inlined members"));
        docPanel.setPolicy(JavaRefactoringSettings.getInstance().PULL_UP_MEMBERS_JAVADOC);
        myDocPanel = docPanel;
        layout.add(docPanel.getComponent());

        VerticalLayout inheritors = VerticalLayout.create(Space.NONE);
        inheritors.add(Label.create(LocalizeValue.localizeTODO("Super class '" + mySuperClass.getQualifiedName() + "' inheritors:")));
        for (PsiClass targetClass : myTargetClasses) {
            Label inheritor = Label.create(LocalizeValue.of("'" + targetClass.getQualifiedName() + "'"));
            inheritor.paddingBuilder().leftSet(Space.LARGE).apply();
            inheritors.add(inheritor);
        }
        layout.add(inheritors);

        layout.add(super.createCenterUIComponent());
        return layout;
    }

    @Override
    protected LocalizeValue getNameLabelText() {
        return LocalizeValue.empty();
    }

    @Override
    protected LocalizeValue getBorderTitle() {
        return RefactoringLocalize.inlineMethodBorderTitle();
    }

    @Override
    protected LocalizeValue getInlineAllText() {
        return RefactoringLocalize.allReferencesAndRemoveSuperClass();
    }

    @Override
    protected LocalizeValue getInlineThisText() {
        return RefactoringLocalize.thisReferenceOnlyAndKeepSuperClass();
    }

    @Override
    protected boolean isInlineThis() {
        return JavaRefactoringSettings.getInstance().INLINE_SUPER_CLASS_THIS;
    }
}
