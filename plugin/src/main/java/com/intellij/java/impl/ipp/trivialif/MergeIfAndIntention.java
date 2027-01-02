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
package com.intellij.java.impl.ipp.trivialif;

import com.intellij.java.analysis.codeInspection.ParenthesesUtils;
import com.intellij.java.impl.ipp.base.Intention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.impl.ipp.psiutils.ConditionalUtils;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.PsiExpression;
import com.intellij.java.language.psi.PsiIfStatement;
import com.intellij.java.language.psi.PsiJavaToken;
import com.intellij.java.language.psi.PsiStatement;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;

import java.util.List;

@ExtensionImpl
public class MergeIfAndIntention extends Intention {
    @Override
    public String getId() {
        return "java.MergeIfAndIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupBoolean()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.mergeIfAndDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.mergeIfAndBefore(),
            JavaIntentionLocalize.mergeIfAndAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.mergeIfAndIntentionName();
    }

    public PsiElementPredicate getElementPredicate() {
        return new MergeIfAndPredicate();
    }

    public void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiJavaToken token =
            (PsiJavaToken) element;
        PsiIfStatement parentStatement =
            (PsiIfStatement) token.getParent();
        if (parentStatement == null) {
            return;
        }
        PsiStatement parentThenBranch = parentStatement.getThenBranch();
        PsiIfStatement childStatement =
            (PsiIfStatement) ConditionalUtils.stripBraces(parentThenBranch);
        PsiExpression childCondition = childStatement.getCondition();
        if (childCondition == null) {
            return;
        }
        String childConditionText;
        if (ParenthesesUtils.getPrecedence(childCondition)
            > ParenthesesUtils.AND_PRECEDENCE) {
            childConditionText = '(' + childCondition.getText() + ')';
        }
        else {
            childConditionText = childCondition.getText();
        }

        PsiExpression parentCondition = parentStatement.getCondition();
        if (parentCondition == null) {
            return;
        }
        String parentConditionText;
        if (ParenthesesUtils.getPrecedence(parentCondition)
            > ParenthesesUtils.AND_PRECEDENCE) {
            parentConditionText = '(' + parentCondition.getText() + ')';
        }
        else {
            parentConditionText = parentCondition.getText();
        }
        PsiStatement childThenBranch = childStatement.getThenBranch();
        if (childThenBranch == null) {
            return;
        }
        String statement = "if(" + parentConditionText + "&&" +
            childConditionText + ')' + childThenBranch.getText();
        replaceStatement(statement, parentStatement);
    }


  /**
   * Merges {@code ifStatement} with the if statement in its then-branch, if {@link MergeIfAndIntention} is available there.
   * The availability check keeps the else-branch of the nested if statement.
   */
  public static void mergeWithNestedIf(PsiIfStatement ifStatement) {
    MergeIfAndIntention intention = new MergeIfAndIntention();
    PsiElement token = ifStatement.getFirstChild();
    if (intention.getElementPredicate().satisfiedBy(token)) {
      intention.processIntention(token);
    }
  }
}
