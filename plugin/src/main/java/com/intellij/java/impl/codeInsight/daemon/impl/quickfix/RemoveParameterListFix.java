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
package com.intellij.java.impl.codeInsight.daemon.impl.quickfix;

import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.PsiMethod;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.inspection.FileModifier;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;

public class RemoveParameterListFix implements LocalQuickFix {

  private final PsiMethod myMethod;

  public RemoveParameterListFix(PsiMethod method) {
    myMethod = method;
  }

  @Override
  public LocalizeValue getName() {
    return LocalizeValue.localizeTODO("Remove parameter list");
  }

  @Override
  public boolean isAvailable(ProblemDescriptor descriptor) {
    return myMethod != null && myMethod.isValid();
  }

  @Override
  public void applyFix(Project project, ProblemDescriptor descriptor) {
    PsiFile file = descriptor.getFile();
    if (!FileModificationService.getInstance().prepareFileForWrite(file)) return;
    PsiMethod emptyMethod = JavaPsiFacade.getElementFactory(project).createMethodFromText("void foo(){}", myMethod);
    myMethod.getParameterList().replace(emptyMethod.getParameterList());
  }

  @Override
  @RequiredReadAction
  public FileModifier getFileModifierForPreview(PsiFile target) {
    return new RemoveParameterListFix(PsiTreeUtil.findSameElementInCopy(myMethod, target));
  }

  @Override
  public boolean startInWriteAction() {
    return true;
  }
}
