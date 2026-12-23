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
 */package com.intellij.java.impl.refactoring.extractSuperclass;

import com.intellij.java.impl.refactoring.MoveDestination;
import com.intellij.java.impl.refactoring.PackageWrapper;
import com.intellij.java.impl.refactoring.move.moveClassesOrPackages.DestinationFolderComboBox;
import com.intellij.java.impl.refactoring.move.moveClassesOrPackages.UnifiedDestinationFolderComboBox;
import com.intellij.java.impl.refactoring.ui.UnifiedPackageNameReferenceEditorCombo;
import com.intellij.java.impl.refactoring.util.RefactoringMessageUtil;
import com.intellij.java.impl.refactoring.util.classMembers.MemberInfo;
import com.intellij.java.language.psi.*;
import consulo.disposer.Disposable;
import consulo.language.editor.refactoring.extractSuperclass.ExtractSuperBaseDialog;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.ui.EditorComboBox;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.localize.LocalizeValue;
import consulo.module.content.ProjectFileIndex;
import consulo.module.content.ProjectRootManager;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.LabeledLayout;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

public abstract class JavaExtractSuperBaseDialog extends ExtractSuperBaseDialog<PsiClass, MemberInfo> {
    private static final String DESTINATION_PACKAGE_RECENT_KEY = "ExtractSuperBase.RECENT_KEYS";

    private @Nullable EditorComboBox myPackageNameBox;
    private @Nullable UnifiedDestinationFolderComboBox myDestinationFolderComboBox;

    public JavaExtractSuperBaseDialog(Project project, PsiClass sourceClass, List<MemberInfo> members, LocalizeValue refactoringName) {
        super(project, sourceClass, members, refactoringName);
    }

    @Override
    @RequiredUIAccess
    protected Component createPackageNameField(Disposable uiDisposable) {
        String name = "";
        PsiFile file = mySourceClass.getContainingFile();
        if (file instanceof PsiJavaFile javaFile) {
            name = javaFile.getPackageName();
        }
        EditorComboBox packageNameBox = UnifiedPackageNameReferenceEditorCombo.create(name, myProject, DESTINATION_PACKAGE_RECENT_KEY);
        myPackageNameBox = packageNameBox;
        return packageNameBox;
    }

    @Override
    @RequiredUIAccess
    protected @Nullable Component createDestinationRootPanel() {
        VirtualFile[] sourceRoots = ProjectRootManager.getInstance(myProject).getContentSourceRoots();
        EditorComboBox packageNameBox = myPackageNameBox;
        if (sourceRoots.length <= 1 || packageNameBox == null) {
            return super.createDestinationRootPanel();
        }
        UnifiedDestinationFolderComboBox destinationFolderComboBox = new UnifiedDestinationFolderComboBox() {
            @Override
            public String getTargetPackage() {
                return getTargetPackageName();
            }
        };
        myDestinationFolderComboBox = destinationFolderComboBox;
        destinationFolderComboBox.setData(myProject, myTargetDirectory, packageNameBox);
        return LabeledLayout.create(RefactoringLocalize.targetDestinationFolder(), destinationFolderComboBox.getComponent());
    }

    @Override
    protected String getTargetPackageName() {
        EditorComboBox packageNameBox = myPackageNameBox;
        return packageNameBox == null ? "" : packageNameBox.getValueOrError().trim();
    }

    @Override
    protected String getSourceClassName() {
        return StringUtil.notNullize(mySourceClass.getQualifiedName());
    }

    @Override
    @RequiredUIAccess
    protected TextBox createExtractedSuperNameField() {
        TextBox superNameField = super.createExtractedSuperNameField();
        superNameField.setValue(StringUtil.notNullize(mySourceClass.getName()));
        superNameField.selectAll();
        return superNameField;
    }

    private PsiDirectory getDirUnderSameSourceRoot(PsiDirectory[] directories) {
        VirtualFile sourceFile = mySourceClass.getContainingFile().getVirtualFile();
        if (sourceFile != null) {
            ProjectFileIndex fileIndex = ProjectRootManager.getInstance(myProject).getFileIndex();
            VirtualFile sourceRoot = fileIndex.getSourceRootForFile(sourceFile);
            if (sourceRoot != null) {
                for (PsiDirectory dir : directories) {
                    if (Comparing.equal(fileIndex.getSourceRootForFile(dir.getVirtualFile()), sourceRoot)) {
                        return dir;
                    }
                }
            }
        }
        return directories[0];
    }

    @Override
    protected void preparePackage() throws OperationFailedException {
        String targetPackageName = getTargetPackageName();
        JavaPsiFacade psiFacade = JavaPsiFacade.getInstance(myProject);
        PsiFile containingFile = mySourceClass.getContainingFile();
        boolean fromDefaultPackage = containingFile instanceof PsiClassOwner classOwner && classOwner.getPackageName().isEmpty();
        if (!(fromDefaultPackage && StringUtil.isEmpty(targetPackageName))
            && !PsiNameHelper.getInstance(myProject).isQualifiedName(targetPackageName)) {
            throw new OperationFailedException("Invalid package name: " + targetPackageName);
        }
        PsiJavaPackage aPackage = psiFacade.findPackage(targetPackageName);
        if (aPackage != null) {
            PsiDirectory[] directories = aPackage.getDirectories(mySourceClass.getResolveScope());
            if (directories.length >= 1) {
                myTargetDirectory = getDirUnderSameSourceRoot(directories);
            }
        }

        PackageWrapper targetPackage = new PackageWrapper(PsiManager.getInstance(myProject), targetPackageName);
        UnifiedDestinationFolderComboBox destinationFolderComboBox = myDestinationFolderComboBox;
        MoveDestination moveDestination = destinationFolderComboBox != null
            ? destinationFolderComboBox.selectDirectory(targetPackage)
            : DestinationFolderComboBox.selectDirectory(null, targetPackage);

        myTargetDirectory = myTargetDirectory != null
            ? myProject.getApplication().runWriteAction((Supplier<PsiDirectory>) () -> moveDestination.getTargetDirectory(getTargetDirectory()))
            : null;

        if (myTargetDirectory == null) {
            throw new OperationFailedException(""); // message already reported by PackageUtil
        }
        String error = RefactoringMessageUtil.checkCanCreateClass(myTargetDirectory, getExtractedSuperName());
        if (error != null) {
            throw new OperationFailedException(error);
        }
    }

    @Override
    protected String getDestinationPackageRecentKey() {
        return DESTINATION_PACKAGE_RECENT_KEY;
    }

    @Override
    protected @Nullable String validateName(String name) {
        return PsiNameHelper.getInstance(myProject).isIdentifier(name)
            ? null
            : RefactoringMessageUtil.getIncorrectIdentifierMessage(name);
    }
}
