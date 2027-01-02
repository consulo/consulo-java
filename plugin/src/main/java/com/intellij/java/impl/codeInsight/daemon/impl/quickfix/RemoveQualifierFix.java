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

import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiExpression;
import com.intellij.java.language.psi.PsiReferenceExpression;
import consulo.annotation.access.RequiredReadAction;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.inspection.FileModifier;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;

/**
 * @author cdr
 */
public class RemoveQualifierFix implements LocalQuickFix {
  private final PsiExpression myQualifier;
  private final PsiReferenceExpression myExpression;
  private final PsiClass myResolved;

  public RemoveQualifierFix(PsiExpression qualifier, PsiReferenceExpression expression, PsiClass resolved) {
    myQualifier = qualifier;
    myExpression = expression;
    myResolved = resolved;
  }

  @Override
  public LocalizeValue getName() {
    return JavaQuickFixLocalize.removeQualifierActionText();
  }

  @Override
  public boolean isAvailable(ProblemDescriptor descriptor) {
    return
      myQualifier != null
      && myQualifier.isValid()
      && myQualifier.getManager().isInProject(myQualifier)
      && myExpression != null
      && myExpression.isValid()
      && myResolved != null
      && myResolved.isValid()
      ;
  }

  @Override
  public void applyFix(Project project, ProblemDescriptor descriptor) {
    PsiFile file = descriptor.getFile();
    if (!FileModificationService.getInstance().prepareFileForWrite(file)) return;
    myQualifier.delete();
    myExpression.bindToElement(myResolved);
  }

  @Override
  @RequiredReadAction
  public FileModifier getFileModifierForPreview(PsiFile target) {
    return new RemoveQualifierFix(
      PsiTreeUtil.findSameElementInCopy(myQualifier, target),
      PsiTreeUtil.findSameElementInCopy(myExpression, target),
      myResolved
    );
  }

  @Override
  public boolean startInWriteAction() {
    return true;
  }
}
