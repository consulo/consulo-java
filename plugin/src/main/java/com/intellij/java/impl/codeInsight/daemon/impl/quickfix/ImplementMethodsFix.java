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
package com.intellij.java.impl.codeInsight.daemon.impl.quickfix;

import com.intellij.java.impl.codeInsight.generation.OverrideImplementUtil;
import com.intellij.java.impl.codeInsight.generation.PsiMethodMember;
import com.intellij.java.language.impl.codeInsight.generation.OverrideImplementExploreUtil;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiEnumConstant;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.PsiModifier;
import com.intellij.java.language.psi.infos.CandidateInfo;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.Result;
import consulo.codeEditor.Editor;
import consulo.externalService.statistic.FeatureUsageTracker;
import consulo.ide.impl.idea.ide.util.MemberChooser;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.WriteCommandAction;
import consulo.language.editor.inspection.EditorQuickFixOnPsiElement;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.util.ProductivityFeatureNames;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.util.collection.ContainerUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public class ImplementMethodsFix extends EditorQuickFixOnPsiElement {
    public ImplementMethodsFix(PsiElement aClass) {
        super(aClass);
    }

    @Override
    public LocalizeValue getText() {
        return JavaQuickFixLocalize.implementMethodsFix();
    }

    @Override
    public boolean isAvailable(
        Project project,
        PsiFile file,
        PsiElement startElement,
        PsiElement endElement
    ) {
        PsiElement myPsiElement = startElement;
        return myPsiElement.isValid() && myPsiElement.getManager().isInProject(myPsiElement);
    }

    @Override
    public void invoke(
        Project project,
        PsiFile file,
        @Nullable final Editor editor,
        PsiElement startElement,
        PsiElement endElement
    ) {
        final PsiElement myPsiElement = startElement;

        if (editor == null || !FileModificationService.getInstance().prepareFileForWrite(myPsiElement.getContainingFile())) {
            return;
        }
        if (myPsiElement instanceof PsiEnumConstant) {
            boolean hasClassInitializer = ((PsiEnumConstant) myPsiElement).getInitializingClass() != null;
            final MemberChooser<PsiMethodMember> chooser = chooseMethodsToImplement(editor, startElement,
                ((PsiEnumConstant) myPsiElement).getContainingClass(), hasClassInitializer
            );
            if (chooser == null) {
                return;
            }

            final List<PsiMethodMember> selectedElements = chooser.getSelectedElements();
            if (selectedElements == null || selectedElements.isEmpty()) {
                return;
            }

            new WriteCommandAction(project, file) {
                @Override
                protected void run(Result result) throws Throwable {
                    PsiClass psiClass = ((PsiEnumConstant) myPsiElement).getOrCreateInitializingClass();
                    OverrideImplementUtil.overrideOrImplementMethodsInRightPlace(
                        editor,
                        psiClass,
                        selectedElements,
                        chooser.isCopyJavadoc(),
                        chooser.isInsertOverrideAnnotation()
                    );
                }
            }.execute();
        }
        else {
            OverrideImplementUtil.chooseAndImplementMethods(project, editor, (PsiClass) myPsiElement);
        }
    }

    @Override
    @RequiredReadAction
    public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
        Editor editor = previewDescriptor.getEditor();
        PsiFile psiFile = previewDescriptor.getFile();
        PsiElement startElement = getStartElement();
        if (startElement == null || startElement.getContainingFile() != psiFile.getOriginalFile()) {
            return IntentionPreviewInfo.EMPTY;
        }
        PsiElement copy = PsiTreeUtil.findSameElementInCopy(startElement, psiFile);
        PsiClass aClass;
        Collection<CandidateInfo> toImplement;
        if (copy instanceof PsiEnumConstant enumConstant) {
            PsiClass containingClass = enumConstant.getContainingClass();
            if (containingClass == null) {
                return IntentionPreviewInfo.EMPTY;
            }
            aClass = enumConstant.getOrCreateInitializingClass();
            toImplement = OverrideImplementExploreUtil.getMapToOverrideImplement(containingClass, true, false).values();
        }
        else if (copy instanceof PsiClass psiClass) {
            aClass = psiClass;
            toImplement = OverrideImplementExploreUtil.getMethodsToOverrideImplement(psiClass, true);
        }
        else {
            return IntentionPreviewInfo.EMPTY;
        }
        OverrideImplementUtil.overrideOrImplementMethodsInRightPlace(editor, aClass, toNonDefaultMembers(toImplement), false, true);
        return IntentionPreviewInfo.DIFF;
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }


    @Nullable
    protected static MemberChooser<PsiMethodMember> chooseMethodsToImplement(
        Editor editor,
        PsiElement startElement,
        PsiClass aClass,
        boolean implemented
    ) {
        FeatureUsageTracker.getInstance().triggerFeatureUsed(ProductivityFeatureNames.CODEASSISTS_OVERRIDE_IMPLEMENT);

        Collection<CandidateInfo> overrideImplement =
            OverrideImplementExploreUtil.getMapToOverrideImplement(aClass, true, implemented).values();
        return OverrideImplementUtil
            .showOverrideImplementChooser(editor, startElement, true, overrideImplement, ContainerUtil.<CandidateInfo>newArrayList());
    }

    @RequiredReadAction
    protected static List<PsiMethodMember> toNonDefaultMembers(Collection<CandidateInfo> candidates) {
        List<PsiMethodMember> members = new ArrayList<>();
        for (CandidateInfo candidate : candidates) {
            if (candidate.getElement() instanceof PsiMethod method && !method.hasModifierProperty(PsiModifier.DEFAULT)) {
                members.add(new PsiMethodMember(candidate));
            }
        }
        return members;
    }
}
