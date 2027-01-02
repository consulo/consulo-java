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
package com.intellij.java.impl.ipp.conditional;

import com.intellij.java.impl.ipp.base.Intention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.PsiConditionalExpression;
import com.intellij.java.language.psi.PsiExpression;
import com.siyeh.ig.psiutils.BoolUtils;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;

import java.util.List;

@ExtensionImpl
public class RemoveConditionalIntention extends Intention {
    @Override
    public String getId() {
        return "java.RemoveConditionalIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupConditionalOperator()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.removeConditionalDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.removeConditionalBefore(),
            JavaIntentionLocalize.removeConditionalAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.removeConditionalIntentionName();
    }

    public PsiElementPredicate getElementPredicate() {
        return new RemoveConditionalPredicate();
    }

    public void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiConditionalExpression expression =
            (PsiConditionalExpression) element;
        PsiExpression condition = expression.getCondition();
        PsiExpression thenExpression = expression.getThenExpression();
        assert thenExpression != null;
        String thenExpressionText = thenExpression.getText();
        if ("true".equals(thenExpressionText)) {
            String newExpression = condition.getText();
            replaceExpression(newExpression, expression);
        }
        else {
            String newExpression =
                BoolUtils.getNegatedExpressionText(condition);
            replaceExpression(newExpression, expression);
        }
    }
}