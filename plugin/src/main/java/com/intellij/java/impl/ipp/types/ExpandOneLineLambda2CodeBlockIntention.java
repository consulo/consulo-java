/*
 * Copyright 2011 Bas Leijdekkers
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
package com.intellij.java.impl.ipp.types;

import com.intellij.java.impl.ipp.base.Intention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.PsiExpression;
import com.intellij.java.language.psi.PsiLambdaExpression;
import com.intellij.java.language.psi.PsiType;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;

import java.util.List;

@ExtensionImpl
public class ExpandOneLineLambda2CodeBlockIntention extends Intention {
  private static final Logger LOG = Logger.getInstance(ExpandOneLineLambda2CodeBlockIntention.class);

  @Override
  public String getId() {
    return "java.ExpandOneLineLambda2CodeBlockIntention";
  }

  @Override
  public LocalizeValue[] getGroupPath() {
    return new LocalizeValue[]{JavaIntentionLocalize.groupDeclaration()};
  }

  @Override
  public LocalizeValue getDescription() {
    return JavaIntentionLocalize.expandOneLineLambda2CodeBlockDescription();
  }

  @Override
  public List<IntentionExample> getExamples() {
    return List.of(new IntentionExample(
      JavaFileType.INSTANCE,
      JavaIntentionLocalize.expandOneLineLambda2CodeBlockBefore(),
      JavaIntentionLocalize.expandOneLineLambda2CodeBlockAfter()
    ));
  }

  @Override
  protected PsiElementPredicate getElementPredicate() {
    return new LambdaExpressionPredicate();
  }

  @Override
  public LocalizeValue getName() {
    return LocalizeValue.localizeTODO("Expand lambda expression body to {...}");
  }

  @Override
  protected void processIntention(PsiElement element) throws IncorrectOperationException {
    PsiLambdaExpression lambdaExpression = PsiTreeUtil.getParentOfType(element, PsiLambdaExpression.class);
    LOG.assertTrue(lambdaExpression != null);
    PsiElement body = lambdaExpression.getBody();
    LOG.assertTrue(body instanceof PsiExpression);
    String blockText = "{";
    blockText += PsiType.VOID.equals(((PsiExpression) body).getType()) ? "" : "return ";
    blockText +=  body.getText() + ";}";

    String resultedLambdaText = lambdaExpression.getParameterList().getText() + "->" + blockText;
    PsiExpression expressionFromText =
      JavaPsiFacade.getElementFactory(element.getProject()).createExpressionFromText(resultedLambdaText, lambdaExpression);
    lambdaExpression.replace(expressionFromText);
  }

  

  private static class LambdaExpressionPredicate implements PsiElementPredicate {
    @Override
    public boolean satisfiedBy(PsiElement element) {
      PsiLambdaExpression lambdaExpression = PsiTreeUtil.getParentOfType(element, PsiLambdaExpression.class);
      if (lambdaExpression != null) {
        return lambdaExpression.getBody() instanceof PsiExpression;
      }
      return false;
    }
  }
}
