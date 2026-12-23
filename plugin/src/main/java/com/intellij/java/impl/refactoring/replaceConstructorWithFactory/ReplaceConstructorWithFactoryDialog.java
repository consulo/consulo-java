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
package com.intellij.java.impl.refactoring.replaceConstructorWithFactory;

import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.ui.UnifiedReferenceEditorCombo;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.PsiModifier;
import com.intellij.java.language.psi.PsiNameHelper;
import consulo.annotation.access.RequiredReadAction;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.java.localize.JavaRefactoringLocalize;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.NameSuggestionsBox;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorComboBox;
import consulo.language.psi.PsiElement;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.project.Project;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.util.FormBuilder;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * @author dsl
 */
public class ReplaceConstructorWithFactoryDialog extends RefactoringDialogDescriptor {
    private static final String RECENTS_KEY = "ReplaceConstructorWithFactory.RECENTS_KEY";

    private final PsiClass myContainingClass;
    private final @Nullable PsiMethod myConstructor;
    private final boolean myIsInner;

    private @Nullable EditorBox myNameField;
    private @Nullable EditorComboBox myTargetClassNameField;
    private @Nullable ComboBox<String> myTargetClassNameCombo;

    ReplaceConstructorWithFactoryDialog(Project project, @Nullable PsiMethod constructor, PsiClass containingClass) {
        super(project, RefactoringLocalize.replaceConstructorWithFactoryMethodTitle());
        myContainingClass = containingClass;
        myConstructor = constructor;
        myIsInner = myContainingClass.getContainingClass() != null && !myContainingClass.hasModifierProperty(PsiModifier.STATIC);
    }

    public String getName() {
        EditorBox nameField = myNameField;
        String name = nameField == null ? null : nameField.getValue();
        return name == null ? "" : name;
    }

    public String getTargetClassName() {
        String name = null;
        if (!myIsInner) {
            EditorComboBox targetClassNameField = myTargetClassNameField;
            name = targetClassNameField == null ? null : targetClassNameField.getValue();
        }
        else {
            ComboBox<String> targetClassNameCombo = myTargetClassNameCombo;
            name = targetClassNameCombo == null ? null : targetClassNameCombo.getValue();
        }
        return name == null ? "" : name.trim();
    }

    @Override
    public String getHelpId() {
        return HelpID.REPLACE_CONSTRUCTOR_WITH_FACTORY;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "#com.intellij.refactoring.replaceConstructorWithFactory.ReplaceConstructorWithFactoryDialog";
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        return myNameField;
    }

    @Override
    @RequiredUIAccess
    @RequiredReadAction
    protected Component createContentComponent(Disposable uiDisposable) {
        String[] nameSuggestions = {
            "create" + myContainingClass.getName(),
            "new" + myContainingClass.getName(),
            "getInstance",
            "newInstance"
        };
        EditorBox nameField = NameSuggestionsBox.create(myProject, nameSuggestions, JavaFileType.INSTANCE);
        nameField.addValueListener(event -> validateButtons());
        myNameField = nameField;

        Component targetClassField;
        if (!myIsInner) {
            EditorComboBox targetClassNameField =
                UnifiedReferenceEditorCombo.create(myContainingClass.getQualifiedName(), myProject, true, RECENTS_KEY);
            targetClassNameField.addValueListener(event -> validateButtons());
            myTargetClassNameField = targetClassNameField;
            targetClassField = targetClassNameField;
        }
        else {
            List<String> list = new ArrayList<>();
            PsiElement parent = myContainingClass;
            while (parent instanceof PsiClass psiClass) {
                list.add(psiClass.getQualifiedName());
                parent = parent.getParent();
            }

            ComboBox<String> targetClassNameCombo = ComboBox.create(list);
            targetClassNameCombo.setValue(list.get(0));
            myTargetClassNameCombo = targetClassNameCombo;
            targetClassField = targetClassNameCombo;
        }

        return FormBuilder.create()
            .addLabeled(RefactoringLocalize.factoryMethodNameLabel(), nameField)
            .addLabeled(RefactoringLocalize.replaceConstructorWithFactoryTargetFqName(), targetClassField)
            .build();
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        String targetClassName = getTargetClassName();
        PsiClass targetClass = JavaPsiFacade.getInstance(myProject).findClass(targetClassName, GlobalSearchScope.allScope(myProject));
        if (targetClass == null) {
            setErrorText(RefactoringLocalize.cannotPerformRefactoringWithReason(RefactoringLocalize.class0NotFound(targetClassName)));
            return;
        }

        if (!CommonRefactoringUtil.checkReadOnlyStatus(myProject, targetClass)) {
            return;
        }

        invokeRefactoring(new ReplaceConstructorWithFactoryProcessor(myProject, myConstructor, myContainingClass, targetClass, getName()));
    }

    @Override
    protected void canRun() throws ConfigurationException {
        String name = getName();
        if (!PsiNameHelper.getInstance(myProject).isIdentifier(name)) {
            throw new ConfigurationException(JavaRefactoringLocalize.replaceConstructorWithFactoryErrorInvalidFactoryMethodName(name));
        }
    }
}
