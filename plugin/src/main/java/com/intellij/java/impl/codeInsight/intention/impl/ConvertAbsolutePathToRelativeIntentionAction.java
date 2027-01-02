/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package com.intellij.java.impl.codeInsight.intention.impl;

import com.intellij.java.language.JavaLanguage;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.codeEditor.Editor;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.SingleFixIntentionTool;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiReference;
import consulo.language.psi.PsiWhiteSpace;
import consulo.language.psi.path.FileReference;
import consulo.language.psi.path.FileReferenceSet;
import consulo.localize.LocalizeValue;
import consulo.xml.language.XmlFileType;
import org.jspecify.annotations.Nullable;

import java.util.List;


/**
 * @author spleaner
 */
@ExtensionImpl
public class ConvertAbsolutePathToRelativeIntentionAction extends SingleFixIntentionTool {
  @Override
  public String getId() {
    return "java.ConvertAbsolutePathToRelativeIntentionAction";
  }

  @Override
  public Language getLanguage() {
    return JavaLanguage.INSTANCE;
  }

  @Override
  public LocalizeValue[] getGroupPath() {
    return new LocalizeValue[]{JavaIntentionLocalize.groupOther()};
  }

  @Override
  public LocalizeValue getDescription() {
    return JavaIntentionLocalize.convertAbsolutePathToRelativeDescription();
  }

  @Override
  public List<IntentionExample> getExamples() {
    return List.of(new IntentionExample(
      XmlFileType.INSTANCE,
      JavaIntentionLocalize.convertAbsolutePathToRelativeBefore(),
      JavaIntentionLocalize.convertAbsolutePathToRelativeAfter()
    ));
  }

  protected boolean isConvertToRelative() {
    return true;
  }

  @Override
  @RequiredReadAction
  protected @Nullable LocalizeValue getFixName(IntentionContext context) {
    Editor editor = context.editor();
    PsiFile file = context.file();
    int offset = editor.getCaretModel().getOffset();
    PsiElement element = file.findElementAt(offset);
    if (element == null || element instanceof PsiWhiteSpace) {
      return null;
    }

    PsiReference reference = file.findReferenceAt(offset);
    FileReference fileReference = reference == null ? null : FileReference.findFileReference(reference);

    if (fileReference != null) {
      FileReferenceSet set = fileReference.getFileReferenceSet();
      FileReference lastReference = set.getLastReference();
      return set.couldBeConvertedTo(isConvertToRelative()) && lastReference != null &&
          (!isConvertToRelative() && !set.isAbsolutePathReference() || isConvertToRelative() && set.isAbsolutePathReference()) &&
          lastReference.resolve() != null ? getName() : null;
    }

    return null;
  }

  @Override
  protected void applyFix(IntentionContext context) {
    Editor editor = context.editor();
    PsiFile file = context.file();
    if (!FileModificationService.getInstance().prepareFileForWrite(file)) {
      return;
    }

    PsiReference reference = file.findReferenceAt(editor.getCaretModel().getOffset());
    FileReference fileReference = reference == null ? null : FileReference.findFileReference(reference);
    if (fileReference != null) {
      FileReference lastReference = fileReference.getFileReferenceSet().getLastReference();
      if (lastReference != null) {
        lastReference.bindToElement(lastReference.resolve(), !isConvertToRelative());
      }
    }
  }

  @Override
  public LocalizeValue getName() {
    return LocalizeValue.localizeTODO("Convert " + (isConvertToRelative() ? "absolute" : "relative") + " path to " + (isConvertToRelative() ? "relative" : "absolute"));
  }

  @Override
  public boolean startInWriteAction() {
    return true;
  }
}
