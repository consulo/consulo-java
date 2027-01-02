/*
 * Copyright 2003-2006 Dave Griffith, Bas Leijdekkers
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

import com.intellij.java.impl.ipp.base.Intention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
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
public class SplitElseIfIntention extends Intention {
    @Override
    public String getId() {
        return "java.SplitElseIfIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupBoolean()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.splitElseIfDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.splitElseIfBefore(),
            JavaIntentionLocalize.splitElseIfAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.splitElseIfIntentionName();
    }

    public PsiElementPredicate getElementPredicate() {
        return new SplitElseIfPredicate();
    }

    public void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiJavaToken token = (PsiJavaToken) element;
        PsiIfStatement parentStatement =
            (PsiIfStatement) token.getParent();
        if (parentStatement == null) {
            return;
        }
        PsiStatement elseBranch = parentStatement.getElseBranch();
        if (elseBranch == null) {
            return;
        }
        String newStatement = '{' + elseBranch.getText() + '}';
        replaceStatement(newStatement, elseBranch);
    }
}