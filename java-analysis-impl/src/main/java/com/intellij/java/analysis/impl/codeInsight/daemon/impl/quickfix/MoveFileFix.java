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
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;

import java.io.IOException;

public class MoveFileFix implements LocalQuickFix {
  private final VirtualFile myFile;
  private final VirtualFile myTarget;
  private final LocalizeValue myMessage;

  public MoveFileFix(VirtualFile file, VirtualFile target, LocalizeValue message) {
    myFile = file;
    myTarget = target;
    myMessage = message;
  }

  @Override
  public LocalizeValue getName() {
    return myMessage;
  }

  @Override
  public boolean isAvailable(ProblemDescriptor descriptor) {
    return true;
  }

  @Override
  public void applyFix(Project project, ProblemDescriptor descriptor) {
    if (myFile.isValid() && myTarget.isValid()) {
      try {
        myFile.move(this, myTarget);
      } catch (IOException e) {
        throw new IncorrectOperationException("Cannot move '" + myFile.getPath() + "' into '" + myTarget.getPath() + "'", (Throwable) e);
      }
    }
  }

  @Override
  public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
    return IntentionPreviewInfo.moveToDirectory(myFile, myTarget);
  }

  @Override
  public boolean startInWriteAction() {
    return true;
  }
}