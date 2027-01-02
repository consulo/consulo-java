/*
 * Copyright 2003-2010 Dave Griffith, Bas Leijdekkers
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
import com.intellij.java.language.psi.*;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiWhiteSpace;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;

import java.util.List;

@ExtensionImpl
public class MergeParallelIfsIntention extends Intention {
    @Override
    public String getId() {
        return "java.MergeParallelIfsIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupBoolean()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.mergeParallelIfsDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.mergeParallelIfsBefore(),
            JavaIntentionLocalize.mergeParallelIfsAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.mergeParallelIfsIntentionName();
    }

    @Override
    public PsiElementPredicate getElementPredicate() {
        return new MergeParallelIfsPredicate();
    }

    @Override
    public void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiJavaToken token = (PsiJavaToken) element;
        PsiIfStatement firstStatement = (PsiIfStatement) token.getParent();
        PsiIfStatement secondStatement =
            (PsiIfStatement) PsiTreeUtil.skipSiblingsForward(firstStatement,
                PsiWhiteSpace.class);
        String statement =
            mergeIfStatements(firstStatement, secondStatement);
        assert firstStatement != null;
        replaceStatement(statement, firstStatement);
        assert secondStatement != null;
        secondStatement.delete();
    }

    private static String mergeIfStatements(PsiIfStatement firstStatement,
                                            PsiIfStatement secondStatement) {
        PsiExpression condition = firstStatement.getCondition();
        String conditionText;
        if (condition == null) {
            conditionText = "";
        }
        else {
            conditionText = condition.getText();
        }
        PsiStatement firstThenBranch = firstStatement.getThenBranch();
        PsiStatement secondThenBranch = secondStatement.getThenBranch();
        String statement = "if(" + conditionText + ')' +
            printStatementsInSequence(firstThenBranch,
                secondThenBranch);
        PsiStatement firstElseBranch = firstStatement.getElseBranch();
        PsiStatement secondElseBranch = secondStatement.getElseBranch();
        if (firstElseBranch != null || secondElseBranch != null) {
            if (firstElseBranch instanceof PsiIfStatement
                && secondElseBranch instanceof PsiIfStatement
                && MergeParallelIfsPredicate.ifStatementsCanBeMerged(
                (PsiIfStatement) firstElseBranch,
                (PsiIfStatement) secondElseBranch)) {
                statement += "else " +
                    mergeIfStatements((PsiIfStatement) firstElseBranch,
                        (PsiIfStatement) secondElseBranch);
            }
            else {
                statement += "else" +
                    printStatementsInSequence(firstElseBranch,
                        secondElseBranch);
            }
        }
        return statement;
    }

    private static String printStatementsInSequence(PsiStatement statement1,
                                                    PsiStatement statement2) {
        if (statement1 == null) {
            return ' ' + statement2.getText();
        }
        if (statement2 == null) {
            return ' ' + statement1.getText();
        }
        StringBuilder out = new StringBuilder();
        out.append('{');
        printStatementStripped(statement1, out);
        printStatementStripped(statement2, out);
        out.append('}');
        return out.toString();
    }

    private static void printStatementStripped(PsiStatement statement,
                                               StringBuilder out) {
        if (statement instanceof PsiBlockStatement) {
            PsiCodeBlock block =
                ((PsiBlockStatement) statement).getCodeBlock();
            PsiElement[] children = block.getChildren();
            for (int i = 1; i < children.length - 1; i++) {
                out.append(children[i].getText());
            }
        }
        else {
            out.append(statement.getText());
        }
    }
}