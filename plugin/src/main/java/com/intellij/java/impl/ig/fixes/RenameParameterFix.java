/*
 * Copyright 2003-2005 Dave Griffith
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
package com.intellij.java.impl.ig.fixes;

import com.siyeh.ig.InspectionGadgetsFix;
import com.siyeh.localize.InspectionGadgetsLocalize;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.refactoring.RefactoringFactory;
import consulo.language.editor.refactoring.RenameRefactoring;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiNamedElement;
import consulo.localize.LocalizeValue;
import consulo.project.Project;

public class RenameParameterFix extends InspectionGadgetsFix {
  private final String m_targetName;


  public RenameParameterFix(String targetName) {
    super();
    m_targetName = targetName;
  }

  public LocalizeValue getName() {
    return InspectionGadgetsLocalize.renametoQuickfix(m_targetName);
  }

  @Override
  public boolean startInWriteAction() {
    return false;
  }

  @Override
  @RequiredReadAction
  public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
    if (!(previewDescriptor.getPsiElement().getParent() instanceof PsiNamedElement namedElement)) {
      return IntentionPreviewInfo.EMPTY;
    }
    namedElement.setName(m_targetName);
    return IntentionPreviewInfo.DIFF;
  }

  public void doFix(Project project, ProblemDescriptor descriptor) {
    PsiElement nameIdentifier = descriptor.getPsiElement();
    PsiElement elementToRename = nameIdentifier.getParent();
    RefactoringFactory factory =
      RefactoringFactory.getInstance(project);
    RenameRefactoring renameRefactoring =
      factory.createRename(elementToRename, m_targetName);
    renameRefactoring.setSearchInComments(false);
    renameRefactoring.setSearchInNonJavaFiles(false);
    renameRefactoring.run();
  }
}
