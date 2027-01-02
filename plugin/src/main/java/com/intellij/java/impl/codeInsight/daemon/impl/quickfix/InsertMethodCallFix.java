/*
 * Copyright 2000-2017 JetBrains s.r.o.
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
import consulo.annotation.access.RequiredReadAction;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.editor.inspection.FileModifier;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.LowPriorityAction;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;


public class InsertMethodCallFix implements LocalQuickFix, LowPriorityAction {
  private final PsiMethodCallExpression myCall;
  private final String myMethodName;

  public InsertMethodCallFix(PsiMethodCallExpression call, PsiMethod method) {
    myCall = call;
    myMethodName = method.getName();
  }

  private InsertMethodCallFix(PsiMethodCallExpression call, String methodName) {
    myCall = call;
    myMethodName = methodName;
  }

  @Override
  public LocalizeValue getName() {
    return JavaQuickFixLocalize.insertSamMethodCallFixName(myMethodName);
  }

  @Override
  public boolean isAvailable(ProblemDescriptor descriptor) {
    Project project = descriptor.getProject();
    return myCall.isValid() && PsiManager.getInstance(project).isInProject(myCall);
  }

  @Override
  public void applyFix(Project project, ProblemDescriptor descriptor) {
    PsiExpression methodExpression = myCall.getMethodExpression();
    PsiElementFactory factory = JavaPsiFacade.getInstance(project).getElementFactory();
    String replacement = methodExpression.getText() + "." + myMethodName;
    methodExpression.replace(factory.createExpressionFromText(replacement, methodExpression));
  }

  @Override
  @RequiredReadAction
  public FileModifier getFileModifierForPreview(PsiFile target) {
    return new InsertMethodCallFix(PsiTreeUtil.findSameElementInCopy(myCall, target), myMethodName);
  }

  @Override
  public boolean startInWriteAction() {
    return true;
  }
}
