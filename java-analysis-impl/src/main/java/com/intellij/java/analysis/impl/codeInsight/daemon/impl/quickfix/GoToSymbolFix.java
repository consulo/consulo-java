/*
 * Copyright 2000-2016 JetBrains s.r.o.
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

import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.NavigatablePsiElement;
import consulo.language.psi.SmartPointerManager;
import consulo.language.psi.SmartPsiElementPointer;
import consulo.localize.LocalizeValue;
import consulo.navigation.NavigationRunner;
import consulo.project.Project;


public class GoToSymbolFix implements LocalQuickFix {
  private final SmartPsiElementPointer<NavigatablePsiElement> myPointer;
  private final LocalizeValue myMessage;

  public GoToSymbolFix(NavigatablePsiElement symbol, LocalizeValue message) {
    myPointer = SmartPointerManager.getInstance(symbol.getProject()).createSmartPsiElementPointer(symbol);
    myMessage = message;
  }

  @Override
  public LocalizeValue getName() {
    return myMessage;
  }

  @Override
  public boolean isAvailable(ProblemDescriptor descriptor) {
    return myPointer.getElement() != null;
  }

  @Override
  public void applyFix(Project project, ProblemDescriptor descriptor) {
    NavigatablePsiElement e = myPointer.getElement();
    if (e != null && e.isValid()) {
      NavigationRunner.navigate(project, e, true);
    }
  }

  @Override
  public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
    NavigatablePsiElement e = myPointer.getElement();
    return e != null ? IntentionPreviewInfo.navigate(e) : IntentionPreviewInfo.EMPTY;
  }

  @Override
  public boolean startInWriteAction() {
    return false;
  }
}