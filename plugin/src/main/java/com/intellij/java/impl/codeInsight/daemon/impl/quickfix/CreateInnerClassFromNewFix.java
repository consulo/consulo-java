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

import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.lang.Comparing;

import java.util.List;

/**
 * @author yole
 */
public class CreateInnerClassFromNewFix extends CreateClassFromNewFix {
  private static final Logger LOG = Logger.getInstance(CreateInnerClassFromNewFix.class);

  public CreateInnerClassFromNewFix(PsiNewExpression expr) {
    super(expr);
  }

  @Override
  public LocalizeValue getText(String varName) {
    return JavaQuickFixLocalize.createInnerClassFromUsageText(CreateClassKind.CLASS.getDescription().capitalize(), varName);
  }

  @Override
  protected boolean isAllowOuterTargetClass() {
    return true;
  }

  @Override
  protected void invokeImpl(PsiClass targetClass) {
    PsiNewExpression newExpression = getNewExpression();
    PsiJavaCodeReferenceElement ref = newExpression.getClassOrAnonymousClassReference();
    assert ref != null;
    String refName = ref.getReferenceName();
    LOG.assertTrue(refName != null);
    PsiClass created = createInnerClass(targetClass, newExpression, refName);

    setupClassFromNewExpression(created, newExpression);

    setupGenericParameters(created, ref);
  }

  private static PsiClass createInnerClass(PsiClass targetClass, PsiNewExpression newExpression, String name) {
    PsiElementFactory elementFactory = JavaPsiFacade.getInstance(newExpression.getProject()).getElementFactory();
    PsiClass created = elementFactory.createClass(name);
    PsiModifierList modifierList = created.getModifierList();
    LOG.assertTrue(modifierList != null);
    modifierList.setModifierProperty(PsiModifier.PRIVATE, true);
    if (PsiUtil.getEnclosingStaticElement(newExpression, targetClass) != null || isInThisOrSuperCall(newExpression)) {
      modifierList.setModifierProperty(PsiModifier.STATIC, true);
    }
    return (PsiClass)targetClass.add(created);
  }

  private static boolean isInThisOrSuperCall(PsiNewExpression newExpression) {
    boolean inFirstConstructorLine = false;
    PsiExpressionStatement expressionStatement = PsiTreeUtil.getParentOfType(newExpression, PsiExpressionStatement.class);
    if (expressionStatement != null) {
      PsiExpression expression = expressionStatement.getExpression();
      if (expression instanceof PsiMethodCallExpression) {
        PsiReferenceExpression methodExpression = ((PsiMethodCallExpression)expression).getMethodExpression();
        PsiElement resolve = methodExpression.resolve();
        if (resolve instanceof PsiMethod && ((PsiMethod)resolve).isConstructor()) {
          PsiElement referenceNameElement = methodExpression.getReferenceNameElement();
          if (referenceNameElement != null) {
            if (Comparing.strEqual(referenceNameElement.getText(), PsiKeyword.THIS) ||
                Comparing.strEqual(referenceNameElement.getText(), PsiKeyword.SUPER)) {
              inFirstConstructorLine = true;
            }
          }
        }
      }
    }
    return inFirstConstructorLine;
  }

  @Override
  @RequiredReadAction
  public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
    PsiFile psiFile = previewDescriptor.getFile();
    PsiNewExpression newExpression = getNewExpression();
    List<PsiClass> targetClasses = newExpression == null ? List.of() : getTargetClasses(newExpression);
    if (targetClasses.isEmpty()) {
      return IntentionPreviewInfo.EMPTY;
    }
    PsiClass targetClass = targetClasses.get(0);
    PsiFile originalFile = psiFile.getOriginalFile();
    if (newExpression.getContainingFile() != originalFile || targetClass.getContainingFile() != originalFile) {
      return IntentionPreviewInfo.EMPTY;
    }
    PsiClass targetCopy = PsiTreeUtil.findSameElementInCopy(targetClass, psiFile);
    PsiNewExpression expressionCopy = PsiTreeUtil.findSameElementInCopy(newExpression, psiFile);
    PsiJavaCodeReferenceElement ref = getReferenceElement(expressionCopy);
    String refName = ref == null ? null : ref.getReferenceName();
    if (refName == null) {
      return IntentionPreviewInfo.EMPTY;
    }
    setupPreviewClass(createInnerClass(targetCopy, expressionCopy, refName), expressionCopy, ref);
    return IntentionPreviewInfo.DIFF;
  }
}