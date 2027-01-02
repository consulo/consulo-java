/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package com.intellij.java.analysis.impl.codeInsight.daemon.impl.quickfix;

import com.intellij.java.language.psi.*;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.util.collection.ContainerUtil;
import consulo.util.lang.StringUtil;

import java.util.List;

public class DeleteRepeatedInterfaceFix implements LocalQuickFix {
  private final PsiTypeElement myConjunct;
  private final List<PsiTypeElement> myConjList;

  public DeleteRepeatedInterfaceFix(PsiTypeElement conjunct, List<PsiTypeElement> conjList) {
    myConjunct = conjunct;
    myConjList = conjList;
  }

  @Override
  public LocalizeValue getName() {
    return LocalizeValue.localizeTODO("Delete repeated '" + myConjunct.getText() + "'");
  }

  @Override
  public boolean isAvailable(ProblemDescriptor descriptor) {
    for (PsiTypeElement element : myConjList) {
      if (!element.isValid()) {
        return false;
      }
    }
    return true;
  }

  @Override
  public void applyFix(Project project, ProblemDescriptor descriptor) {
    PsiFile file = descriptor.getFile();
    if (!FileModificationService.getInstance().prepareFileForWrite(file)) {
      return;
    }
    PsiTypeCastExpression castExpression = PsiTreeUtil.getParentOfType(myConjunct,
        PsiTypeCastExpression.class);
    if (castExpression != null) {
      PsiTypeElement castType = castExpression.getCastType();
      if (castType != null) {
        PsiType type = castType.getType();
        if (type instanceof PsiIntersectionType) {
          String typeText = StringUtil.join(ContainerUtil.filter(myConjList,
              element -> element != myConjunct), element -> element.getText(), " & ");
          PsiTypeCastExpression newCastExpr = (PsiTypeCastExpression) JavaPsiFacade.getElementFactory
              (project).createExpressionFromText("(" + typeText + ")a", castType);
          CodeStyleManager.getInstance(project).reformat(castType.replace(newCastExpr.getCastType()));
        }
      }
    }
  }

  @Override
  public boolean startInWriteAction() {
    return true;
  }
}
