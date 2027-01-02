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

import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.JavaTokenType;
import com.intellij.java.language.psi.PsiExpression;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

/**
 * Makes a string literal of the character literal at the caret. Offered by {@link ConvertToStringLiteralAction} and by the highlighting of
 * a wrong type.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
public class ConvertToStringLiteralFix implements LocalQuickFix {
  @Override
  public LocalizeValue getName() {
    return JavaQuickFixLocalize.convertToStringText();
  }

  @Override
  @RequiredReadAction
  public boolean isAvailable(ProblemDescriptor descriptor) {
    return PsiUtil.isJavaToken(findLiteral(descriptor), JavaTokenType.CHARACTER_LITERAL);
  }

  @Override
  @RequiredWriteAction
  public void applyFix(Project project, ProblemDescriptor descriptor) {
    PsiElement element = findLiteral(descriptor);
    if (!PsiUtil.isJavaToken(element, JavaTokenType.CHARACTER_LITERAL)) {
      return;
    }
    String text = StringUtil.unescapeStringCharacters(element.getText());
    int length = text.length();
    if (length > 1 && text.charAt(0) == '\'' && text.charAt(length - 1) == '\'') {
      String value = StringUtil.escapeStringCharacters(text.substring(1, length - 1));
      PsiExpression expression = JavaPsiFacade.getElementFactory(project).createExpressionFromText('"' + value + '"', null);
      PsiElement literal = expression.getFirstChild();
      if (PsiUtil.isJavaToken(literal, JavaTokenType.STRING_LITERAL)) {
        element.replace(literal);
      }
    }
  }

  @RequiredReadAction
  private static @Nullable PsiElement findLiteral(ProblemDescriptor descriptor) {
    return descriptor.getFile().findElementAt(descriptor.getOffset());
  }
}
