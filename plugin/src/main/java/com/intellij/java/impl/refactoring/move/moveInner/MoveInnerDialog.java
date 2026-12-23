/*
 * Copyright 2000-2012 JetBrains s.r.o.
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

/**
 * created at Sep 24, 2001
 * @author Jeka
 */
package com.intellij.java.impl.refactoring.move.moveInner;

import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.JavaRefactoringSettings;
import com.intellij.java.impl.refactoring.PackageWrapper;
import com.intellij.java.impl.refactoring.move.MoveInstanceMembersUtil;
import com.intellij.java.impl.refactoring.move.moveClassesOrPackages.UnifiedDestinationFolderComboBox;
import com.intellij.java.impl.refactoring.ui.UnifiedPackageNameReferenceEditorCombo;
import com.intellij.java.impl.refactoring.util.RefactoringMessageUtil;
import com.intellij.java.impl.refactoring.util.RefactoringUtil;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.JavaDirectoryService;
import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiJavaPackage;
import com.intellij.java.language.psi.PsiMember;
import com.intellij.java.language.psi.PsiModifier;
import com.intellij.java.language.psi.PsiNameHelper;
import com.intellij.java.language.psi.PsiType;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.codeStyle.VariableKind;
import com.intellij.java.language.psi.util.InheritanceUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.disposer.Disposable;
import consulo.java.localize.JavaRefactoringLocalize;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.rename.SuggestedNameInfo;
import consulo.language.editor.refactoring.ui.NameSuggestionsBox;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorComboBox;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiManager;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.module.content.ProjectRootManager;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.Comparing;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

public class MoveInnerDialog extends RefactoringDialogDescriptor {
    private static final String RECENTS_KEY = "MoveInnerDialog.RECENTS_KEY";

    private final PsiClass myInnerClass;
    private final PsiElement myTargetContainer;
    private final MoveInnerProcessor myProcessor;
    private final PsiClass myOuterClass;

    private @Nullable TextBox myClassNameField;
    private @Nullable EditorBox myParameterField;
    private @Nullable CheckBox myCbPassOuterClass;
    private @Nullable CheckBox myCbSearchInComments;
    private @Nullable CheckBox myCbSearchForTextOccurences;
    private @Nullable EditorComboBox myPackageNameField;
    private @Nullable UnifiedDestinationFolderComboBox myDestinationFolderField;
    private @Nullable SuggestedNameInfo mySuggestedNameInfo;

    public MoveInnerDialog(Project project, PsiClass innerClass, MoveInnerProcessor processor, PsiElement targetContainer) {
        super(project, RefactoringLocalize.moveInnerToUpperLevelTitle());
        myInnerClass = innerClass;
        myTargetContainer = targetContainer;
        myOuterClass = myInnerClass.getContainingClass();
        myProcessor = processor;
    }

    public boolean isSearchInComments() {
        return isSelected(myCbSearchInComments);
    }

    public boolean isSearchInNonJavaFiles() {
        return isSelected(myCbSearchForTextOccurences);
    }

    public String getClassName() {
        TextBox classNameField = myClassNameField;
        String name = classNameField == null ? null : classNameField.getValue();
        return name == null ? "" : name.trim();
    }

    public @Nullable String getParameterName() {
        EditorBox parameterField = myParameterField;
        if (parameterField != null) {
            String name = parameterField.getValue();
            return name == null ? "" : name;
        }
        else {
            return null;
        }
    }

    public boolean isPassOuterClass() {
        return isSelected(myCbPassOuterClass);
    }

    public PsiClass getInnerClass() {
        return myInnerClass;
    }

    private static boolean isSelected(@Nullable CheckBox checkBox) {
        return checkBox != null && checkBox.getValueOrError();
    }

    public static boolean isThisNeeded(PsiClass innerClass, PsiClass outerClass) {
        Map<PsiClass, Set<PsiMember>> classesToMembers = MoveInstanceMembersUtil.getThisClassesToMembers(innerClass);
        for (PsiClass psiClass : classesToMembers.keySet()) {
            if (InheritanceUtil.isInheritorOrSelf(outerClass, psiClass, true)) {
                return true;
            }
        }
        return false;
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        return myClassNameField;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "#com.intellij.refactoring.move.moveInner.MoveInnerDialog";
    }

    @Override
    public String getHelpId() {
        return HelpID.MOVE_INNER_UPPER;
    }

    @Override
    @RequiredUIAccess
    @RequiredReadAction
    protected Component createContentComponent(Disposable uiDisposable) {
        TextBox classNameField = TextBox.create(myInnerClass.getName());
        classNameField.selectAll();
        classNameField.addValueListener(event -> validateButtons());
        myClassNameField = classNameField;

        boolean isStatic = myInnerClass.hasModifierProperty(PsiModifier.STATIC);
        EditorBox parameterField;
        if (!isStatic) {
            PsiType outerType = JavaPsiFacade.getInstance(myProject).getElementFactory().createType(myOuterClass);
            SuggestedNameInfo suggestedNameInfo =
                JavaCodeStyleManager.getInstance(myProject).suggestVariableName(VariableKind.PARAMETER, null, null, outerType);
            mySuggestedNameInfo = suggestedNameInfo;
            parameterField = NameSuggestionsBox.create(myProject, suggestedNameInfo.names, JavaFileType.INSTANCE);
        }
        else {
            parameterField = NameSuggestionsBox.create(myProject, new String[]{""}, JavaFileType.INSTANCE);
        }
        parameterField.addValueListener(event -> validateButtons());
        myParameterField = parameterField;

        CheckBox passOuterClass = CheckBox.create(RefactoringLocalize.passOuterClassInstanceAsParameter());
        myCbPassOuterClass = passOuterClass;
        if (!isStatic) {
            boolean thisNeeded = isThisNeeded(myInnerClass, myOuterClass);
            passOuterClass.setValue(thisNeeded);
            parameterField.setEnabled(thisNeeded);
            passOuterClass.addValueListener(event -> parameterField.setEnabled(Boolean.TRUE.equals(event.getValue())));
        }
        else {
            passOuterClass.setValue(false);
            passOuterClass.setEnabled(false);
            parameterField.setEnabled(false);
        }

        CheckBox searchInComments = CheckBox.create(RefactoringLocalize.searchInCommentsAndStrings());
        myCbSearchInComments = searchInComments;
        CheckBox searchForTextOccurrences = CheckBox.create(RefactoringLocalize.searchForTextOccurrences());
        myCbSearchForTextOccurences = searchForTextOccurrences;

        FormBuilder form = FormBuilder.create()
            .addLabeled(RefactoringLocalize.classNamePrompt(), classNameField);

        if (myTargetContainer instanceof PsiDirectory directory) {
            PsiJavaPackage psiPackage = getTargetPackage();
            String packageName = psiPackage == null ? "" : psiPackage.getQualifiedName();
            EditorComboBox packageNameField = UnifiedPackageNameReferenceEditorCombo.create(packageName, myProject, RECENTS_KEY);
            if (psiPackage != null) {
                List<String> items = new ArrayList<>();
                items.add(packageName);
                for (String item : packageNameField.getItems()) {
                    if (!item.equals(packageName)) {
                        items.add(item);
                    }
                }
                packageNameField.setItems(items);
                packageNameField.setValue(packageName);
            }
            myPackageNameField = packageNameField;
            form.addLabeled(JavaRefactoringLocalize.moveInnerPackageNameLabel(), packageNameField);

            if (ProjectRootManager.getInstance(myProject).getContentSourceRoots().length > 1) {
                UnifiedDestinationFolderComboBox destinationFolderField = new UnifiedDestinationFolderComboBox() {
                    @Override
                    public String getTargetPackage() {
                        return getPackageName();
                    }
                };
                destinationFolderField.setData(myProject, directory, packageNameField);
                myDestinationFolderField = destinationFolderField;
                form.addLabeled(RefactoringLocalize.targetDestinationFolder(), destinationFolderField.getComponent());
            }
        }

        VerticalLayout layout = VerticalLayout.create();
        layout.add(form.build());
        layout.add(passOuterClass);
        layout.add(FormBuilder.create().addLabeled(RefactoringLocalize.parameterNamePrompt(), parameterField).build());
        layout.add(searchInComments);
        layout.add(searchForTextOccurrences);
        return layout;
    }

    private String getPackageName() {
        EditorComboBox packageNameField = myPackageNameField;
        String name = packageNameField == null ? null : packageNameField.getValue();
        return name == null ? "" : name.trim();
    }

    @RequiredUIAccess
    private @Nullable PsiElement getTargetContainer() {
        if (myTargetContainer instanceof PsiDirectory psiDirectory) {
            PsiJavaPackage oldPackage = getTargetPackage();
            String name = oldPackage == null ? "" : oldPackage.getQualifiedName();
            String targetName = getPackageName();
            if (!Comparing.equal(name, targetName)) {
                PackageWrapper newPackage = new PackageWrapper(PsiManager.getInstance(myProject), targetName);
                UnifiedDestinationFolderComboBox destinationFolderField = myDestinationFolderField;
                if (destinationFolderField != null) {
                    return Application.get().runWriteAction(
                        (Supplier<PsiDirectory>) () -> {
                            try {
                                return destinationFolderField.selectDirectory(newPackage).getTargetDirectory(psiDirectory);
                            }
                            catch (IncorrectOperationException e) {
                                return null;
                            }
                        }
                    );
                }

                VirtualFile targetSourceRoot = ProjectRootManager.getInstance(myProject).getContentSourceRoots()[0];
                PsiDirectory dir = RefactoringUtil.findPackageDirectoryInSourceRoot(newPackage, targetSourceRoot);
                if (dir == null) {
                    dir = Application.get().runWriteAction((Supplier<PsiDirectory>) () -> {
                        try {
                            return RefactoringUtil.createPackageDirectoryInSourceRoot(newPackage, targetSourceRoot);
                        }
                        catch (IncorrectOperationException e) {
                            return null;
                        }
                    });
                }
                return dir;
            }
        }
        return myTargetContainer;
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        String message = null;
        String className = getClassName();
        String parameterName = getParameterName();
        PsiNameHelper nameHelper = PsiNameHelper.getInstance(myProject);
        if ("".equals(className)) {
            message = RefactoringLocalize.noClassNameSpecified().get();
        }
        else {
            if (!nameHelper.isIdentifier(className)) {
                message = RefactoringMessageUtil.getIncorrectIdentifierMessage(className);
            }
            else {
                if (isPassOuterClass()) {
                    if ("".equals(parameterName)) {
                        message = RefactoringLocalize.noParameterNameSpecified().get();
                    }
                    else {
                        if (!nameHelper.isIdentifier(parameterName)) {
                            message = RefactoringMessageUtil.getIncorrectIdentifierMessage(parameterName);
                        }
                    }
                }
                if (message == null) {
                    if (myTargetContainer instanceof PsiClass targetClass) {
                        PsiClass[] classes = targetClass.getInnerClasses();
                        for (PsiClass aClass : classes) {
                            if (className.equals(aClass.getName())) {
                                message = RefactoringLocalize.innerClassExists(className, targetClass.getName()).get();
                                break;
                            }
                        }
                    }
                    else if (myTargetContainer instanceof PsiDirectory directory) {
                        message = RefactoringMessageUtil.checkCanCreateClass(directory, className);
                    }
                }
            }
        }

        if (message != null) {
            setErrorText(LocalizeValue.ofNullable(message));
            return;
        }

        JavaRefactoringSettings.getInstance().MOVE_INNER_PREVIEW_USAGES = isPreviewUsages();
        SuggestedNameInfo suggestedNameInfo = mySuggestedNameInfo;
        if (isPassOuterClass() && suggestedNameInfo != null) {
            suggestedNameInfo.nameChosen(getParameterName());
        }

        PsiElement target = getTargetContainer();
        if (target == null) {
            return;
        }
        myProcessor.setup(getInnerClass(), className, isPassOuterClass(), parameterName,
            isSearchInComments(), isSearchInNonJavaFiles(), target
        );
        invokeRefactoring(myProcessor);
    }

    private @Nullable PsiJavaPackage getTargetPackage() {
        if (myTargetContainer instanceof PsiDirectory directory) {
            return JavaDirectoryService.getInstance().getPackage(directory);
        }
        return null;
    }
}
