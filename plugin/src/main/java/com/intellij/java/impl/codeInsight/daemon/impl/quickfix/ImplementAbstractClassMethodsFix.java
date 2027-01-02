/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.TypeConversionUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.Result;
import consulo.codeEditor.Editor;
import consulo.ide.impl.idea.ide.util.MemberChooser;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.WriteCommandAction;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ImplementAbstractClassMethodsFix extends ImplementMethodsFix {
  public ImplementAbstractClassMethodsFix(PsiElement highlightElement) {
    super(highlightElement);
  }

  @Override
  public boolean isAvailable(Project project,
                             PsiFile file,
                             PsiElement startElement,
                             PsiElement endElement) {
    if (startElement instanceof PsiNewExpression) {
      PsiElementFactory elementFactory = JavaPsiFacade.getElementFactory(project);
      String startElementText = startElement.getText();
      try {
        PsiNewExpression newExpression =
            (PsiNewExpression) elementFactory.createExpressionFromText(startElementText + "{}", startElement);
        if (newExpression.getAnonymousClass() == null) {
          try {
            newExpression = (PsiNewExpression) elementFactory.createExpressionFromText(startElementText + "){}", startElement);
          } catch (IncorrectOperationException e) {
            return false;
          }
          if (newExpression.getAnonymousClass() == null) return false;
        }
      } catch (IncorrectOperationException e) {
        return false;
      }
      return true;
    }
    return false;
  }

  @Override
  public void invoke(final Project project,
                     PsiFile file,
                     @Nullable final Editor editor,
                     final PsiElement startElement,
                     PsiElement endElement) {
    PsiFile containingFile = startElement.getContainingFile();
    if (editor == null || !FileModificationService.getInstance().prepareFileForWrite(containingFile)) return;
    PsiJavaCodeReferenceElement classReference = ((PsiNewExpression) startElement).getClassReference();
    if (classReference == null) return;
    PsiClass psiClass = (PsiClass) classReference.resolve();
    if (psiClass == null) return;
    final MemberChooser<PsiMethodMember> chooser = chooseMethodsToImplement(editor, startElement, psiClass, false);
    if (chooser == null) return;

    final List<PsiMethodMember> selectedElements = chooser.getSelectedElements();
    if (selectedElements == null || selectedElements.isEmpty()) return;

    new WriteCommandAction(project, file) {
      @Override
      protected void run(Result result) throws Throwable {
        implementNewMethods(
            project,
            editor,
            (PsiNewExpression) startElement,
            selectedElements,
            chooser.isCopyJavadoc(),
            chooser.isInsertOverrideAnnotation()
        );
      }
    }.execute();
  }

  private static void implementNewMethods(
      Project project,
      Editor editor,
      PsiNewExpression startElement,
      List<PsiMethodMember> selectedElements,
      boolean copyJavadoc,
      boolean insertOverrideAnnotation
  ) {
    PsiNewExpression newExpression =
        (PsiNewExpression) JavaPsiFacade.getElementFactory(project).createExpressionFromText(startElement.getText() + "{}", startElement);
    newExpression = (PsiNewExpression) startElement.replace(newExpression);
    PsiClass psiClass = newExpression.getAnonymousClass();
    if (psiClass == null) return;
    Map<PsiClass, PsiSubstitutor> subst = new HashMap<PsiClass, PsiSubstitutor>();
    for (PsiMethodMember selectedElement : selectedElements) {
      PsiClass baseClass = selectedElement.getElement().getContainingClass();
      if (baseClass != null) {
        PsiSubstitutor substitutor = subst.get(baseClass);
        if (substitutor == null) {
          substitutor = TypeConversionUtil.getSuperClassSubstitutor(baseClass, psiClass, PsiSubstitutor.EMPTY);
          subst.put(baseClass, substitutor);
        }
        selectedElement.setSubstitutor(substitutor);
      }
    }
    OverrideImplementUtil.overrideOrImplementMethodsInRightPlace(editor, psiClass, selectedElements, copyJavadoc,
        insertOverrideAnnotation);
  }

  @Override
  @RequiredReadAction
  public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
    Editor editor = previewDescriptor.getEditor();
    PsiFile psiFile = previewDescriptor.getFile();
    if (!(getStartElement() instanceof PsiNewExpression newExpression) || newExpression.getContainingFile() != psiFile.getOriginalFile()) {
      return IntentionPreviewInfo.EMPTY;
    }
    PsiJavaCodeReferenceElement classReference = newExpression.getClassReference();
    if (classReference == null || !(classReference.resolve() instanceof PsiClass psiClass)) {
      return IntentionPreviewInfo.EMPTY;
    }
    implementNewMethods(
        project,
        editor,
        PsiTreeUtil.findSameElementInCopy(newExpression, psiFile),
        toNonDefaultMembers(OverrideImplementExploreUtil.getMapToOverrideImplement(psiClass, true, false).values()),
        false,
        true
    );
    return IntentionPreviewInfo.DIFF;
  }
}
