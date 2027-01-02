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
package com.intellij.java.impl.codeInsight.daemon.impl.quickfix;

import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.JavaTokenType;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.IntentionHolder;
import consulo.language.editor.intention.IntentionTool;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;

import java.util.List;

@ExtensionImpl
public class ConvertToStringLiteralAction extends IntentionTool {
  @Override
  public String getId() {
    return "java.ConvertToStringLiteralAction";
  }

  @Override
  public Language getLanguage() {
    return JavaLanguage.INSTANCE;
  }

  @Override
  public LocalizeValue[] getGroupPath() {
    return new LocalizeValue[]{JavaIntentionLocalize.groupStrings()};
  }

  @Override
  public LocalizeValue getDescription() {
    return JavaIntentionLocalize.convertToStringLiteralDescription();
  }

  @Override
  public List<IntentionExample> getExamples() {
    return List.of(new IntentionExample(
      JavaFileType.INSTANCE,
      JavaIntentionLocalize.convertToStringLiteralBefore(),
      JavaIntentionLocalize.convertToStringLiteralAfter()
    ));
  }

  @Override
  public LocalizeValue getName() {
    return JavaQuickFixLocalize.convertToStringText();
  }

  @Override
  @RequiredReadAction
  public void buildFixes(IntentionContext context, IntentionHolder holder) {
    PsiElement element = context.findLeaf();
    if (PsiUtil.isJavaToken(element, JavaTokenType.CHARACTER_LITERAL)) {
      holder.registerFix(element, new ConvertToStringLiteralFix());
    }
  }
}
