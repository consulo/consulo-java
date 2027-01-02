/*
 * Copyright 2000-2011 JetBrains s.r.o.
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

/*
 * Created by IntelliJ IDEA.
 * User: cdr
 * Date: Jul 20, 2007
 * Time: 2:57:38 PM
 */
package com.intellij.java.impl.codeInsight.intention.impl;

import com.intellij.java.analysis.impl.codeInsight.intention.AddAnnotationFix;
import com.intellij.java.analysis.impl.codeInsight.intention.AddAnnotationPsiFix;
import com.intellij.java.impl.psi.codeStyle.JavaCodeStyle;
import com.intellij.java.language.codeInsight.AnnotationUtil;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.language.codeStyle.CodeStyle;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.SingleFixIntentionTool;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

public abstract class AddAnnotationIntention extends SingleFixIntentionTool {
  @Override
  public LocalizeValue getName() {
    return CodeInsightLocalize.intentionAddAnnotationFamily();
  }

  public abstract Pair<String, String[]> getAnnotations(Project project);

  // include not in project files
  @Override
  @RequiredReadAction
  protected @Nullable LocalizeValue getFixName(IntentionContext context) {
    Project project = context.project();
    Editor editor = context.editor();
    PsiFile file = context.file();
    PsiModifierListOwner owner = AddAnnotationPsiFix.getContainer(file, editor.getCaretModel().getOffset());
    if (owner == null || owner.getManager().isInProject(owner) && !JavaCodeStyle.of(CodeStyle.getSettings(project)).get(JavaCodeStyle.USE_EXTERNAL_ANNOTATIONS)) {
      return null;
    }
    Pair<String, String[]> annotations = getAnnotations(project);
    String toAdd = annotations.first;
    String[] toRemove = annotations.second;
    if (toRemove.length > 0 && AnnotationUtil.isAnnotated(owner, toRemove[0], false, false)) {
      return null;
    }
    if (AnnotationUtil.isAnnotated(owner, toAdd, false, false)) {
      return null;
    }

    LocalizeValue text = AddAnnotationPsiFix.calcText(owner, toAdd);
    if (owner instanceof PsiMethod method) {
      PsiType returnType = method.getReturnType();

      return returnType != null && !(returnType instanceof PsiPrimitiveType) ? text : null;
    }

    return !(owner instanceof PsiClass) || PsiUtil.isLanguageLevel8OrHigher(owner) ? text : null;
  }

  @Override
  protected void applyFix(IntentionContext context) {
    Project project = context.project();
    Editor editor = context.editor();
    PsiFile file = context.file();
    PsiModifierListOwner owner = AddAnnotationPsiFix.getContainer(file, editor.getCaretModel().getOffset());
    if (owner == null || !owner.isValid()) {
      return;
    }
    Pair<String, String[]> annotations = getAnnotations(project);
    String toAdd = annotations.first;
    String[] toRemove = annotations.second;
    AddAnnotationFix fix = new AddAnnotationFix(toAdd, owner, toRemove);
    fix.applyFix();
  }

  @Override
  @RequiredReadAction
  protected IntentionPreviewInfo generatePreview(IntentionContext previewContext) {
    return IntentionPreviewInfo.EMPTY;
  }
}