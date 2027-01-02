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
package com.intellij.java.impl.codeInsight.intention.impl;

import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.JavaTokenType;
import com.intellij.java.language.psi.PsiElementFactory;
import com.intellij.java.language.psi.PsiJavaToken;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.ElementIntentionTool;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * @author Danila Ponomarenko
 */
@ExtensionImpl
public class BreakStringOnLineBreaksIntentionAction extends ElementIntentionTool {
  @Override
  public String getId() {
    return "java.BreakStringOnLineBreaksIntentionAction";
  }

  @Override
  public Language getLanguage() {
    return JavaLanguage.INSTANCE;
  }

  @Override
  public LocalizeValue[] getGroupPath() {
    return new LocalizeValue[]{JavaIntentionLocalize.groupRefactorings()};
  }

  @Override
  public LocalizeValue getDescription() {
    return JavaIntentionLocalize.breakStringOnLineBreaksDescription();
  }

  @Override
  public List<IntentionExample> getExamples() {
    return List.of(new IntentionExample(
      JavaFileType.INSTANCE,
      JavaIntentionLocalize.breakStringOnLineBreaksBefore(),
      JavaIntentionLocalize.breakStringOnLineBreaksAfter()
    ));
  }

  @Override
  @RequiredReadAction
  protected @Nullable LocalizeValue getFixName(IntentionContext context, PsiElement element) {
    if (!(element instanceof PsiJavaToken)) {
      return null;
    }

    PsiJavaToken token = (PsiJavaToken)element;

    if (token.getTokenType() != JavaTokenType.STRING_LITERAL) {
      return null;
    }

    String text = token.getText();
    if (text == null) {
      return null;
    }

    int indexOfSlashN = text.indexOf("\\n");
    if (indexOfSlashN == -1 || Comparing.equal(text.substring(indexOfSlashN, text.length()), "\\n\"")){
      return null;
    }

    int indexOfSlashNSlashR = text.indexOf("\\n\\r");
    return indexOfSlashNSlashR == -1 || !Comparing.equal(text.substring(indexOfSlashNSlashR, text.length()), "\\n\\r\"") ? getName() : null;
  }

  @Override
  protected void applyFix(IntentionContext context, PsiElement element) {
    Project project = context.project();
    if (!(element instanceof PsiJavaToken)) {
      return;
    }

    PsiJavaToken token = (PsiJavaToken)element;

    if (token.getTokenType() != JavaTokenType.STRING_LITERAL) {
      return;
    }


    String text = token.getText();
    if (text == null) {
      return;
    }

    PsiElementFactory factory = JavaPsiFacade.getElementFactory(project);
    token.replace(factory.createExpressionFromText(breakOnLineBreaks(text), element));
  }


  private static String breakOnLineBreaks(String string) {
    String result = StringUtil.replace(
      string,
      new String[]{"\\n\\r", "\\n"},
      new String[]{"\\n\\r\" + \n\"", "\\n\" + \n\""}
    );

    String redundantSuffix = " + \n\"\"";

    return result.endsWith(redundantSuffix) ? result.substring(0, result.length() - redundantSuffix.length()) : result;
  }

  @Override
  public LocalizeValue getName() {
    return CodeInsightLocalize.intentionBreakStringOnLineBreaksText();
  }
}
