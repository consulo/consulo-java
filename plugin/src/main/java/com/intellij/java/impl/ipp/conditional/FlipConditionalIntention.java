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
public class FlipConditionalIntention extends Intention {
    @Override
    public String getId() {
        return "java.FlipConditionalIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupConditionalOperator()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.flipConditionalDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.flipConditionalBefore(),
            JavaIntentionLocalize.flipConditionalAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.flipConditionalIntentionName();
    }

    public PsiElementPredicate getElementPredicate() {
        return new FlipConditionalPredicate();
    }

    public void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiConditionalExpression exp =
            (PsiConditionalExpression) element;

        PsiExpression condition = exp.getCondition();
        PsiExpression elseExpression = exp.getElseExpression();
        PsiExpression thenExpression = exp.getThenExpression();
        assert elseExpression != null;
        assert thenExpression != null;
        String newExpression =
            BoolUtils.getNegatedExpressionText(condition) + '?' +
                elseExpression.getText() +
                ':' +
                thenExpression.getText();
        replaceExpression(newExpression, exp);
    }
}
