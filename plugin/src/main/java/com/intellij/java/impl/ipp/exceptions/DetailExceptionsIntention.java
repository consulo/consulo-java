/*
 * Copyright 2003-2013 Dave Griffith, Bas Leijdekkers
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
package com.intellij.java.impl.ipp.exceptions;

import com.intellij.java.impl.ipp.base.Intention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;

import java.util.*;

@ExtensionImpl
public class DetailExceptionsIntention extends Intention {
    @Override
    public String getId() {
        return "java.DetailExceptionsIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupOther()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.detailExceptionsDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.detailExceptionsBefore(),
            JavaIntentionLocalize.detailExceptionsAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.detailExceptionsIntentionName();
    }

    @Override
    public PsiElementPredicate getElementPredicate() {
        return new DetailExceptionsPredicate();
    }

    @Override
    public void processIntention(PsiElement element) throws IncorrectOperationException {
        PsiJavaToken token = (PsiJavaToken) element;
        PsiElement parent = token.getParent();
        if (parent instanceof PsiCatchSection) {
            parent = parent.getParent();
        }
        if (!(parent instanceof PsiTryStatement)) {
            return;
        }
        PsiTryStatement tryStatement = (PsiTryStatement) parent;
        StringBuilder newTryStatement = new StringBuilder("try");
        Set<PsiType> exceptionsThrown = new HashSet<PsiType>();
        PsiResourceList resourceList = tryStatement.getResourceList();
        if (resourceList != null) {
            newTryStatement.append(resourceList.getText());
            ExceptionUtils.calculateExceptionsThrownForResourceList(resourceList, exceptionsThrown);
        }
        PsiCodeBlock tryBlock = tryStatement.getTryBlock();
        if (tryBlock == null) {
            return;
        }
        String tryBlockText = tryBlock.getText();
        newTryStatement.append(tryBlockText);
        ExceptionUtils.calculateExceptionsThrownForCodeBlock(tryBlock, exceptionsThrown);
        Comparator<PsiType> comparator = new HierarchicalTypeComparator();
        List<PsiType> exceptionsAlreadyEmitted = new ArrayList<PsiType>();
        PsiCatchSection[] catchSections = tryStatement.getCatchSections();
        for (PsiCatchSection catchSection : catchSections) {
            PsiParameter parameter = catchSection.getParameter();
            PsiCodeBlock block = catchSection.getCatchBlock();
            if (parameter != null && block != null) {
                PsiType caughtType = parameter.getType();
                List<PsiType> exceptionsToExpand = new ArrayList<PsiType>(10);
                for (Object aExceptionsThrown : exceptionsThrown) {
                    PsiType thrownType = (PsiType) aExceptionsThrown;
                    if (caughtType.isAssignableFrom(thrownType)) {
                        exceptionsToExpand.add(thrownType);
                    }
                }
                exceptionsToExpand.removeAll(exceptionsAlreadyEmitted);
                Collections.sort(exceptionsToExpand, comparator);
                for (PsiType thrownType : exceptionsToExpand) {
                    newTryStatement.append("catch(").append(thrownType.getCanonicalText()).append(' ').append(parameter.getName()).append(')');
                    newTryStatement.append(block.getText());
                    exceptionsAlreadyEmitted.add(thrownType);
                }
            }
        }
        PsiCodeBlock finallyBlock = tryStatement.getFinallyBlock();
        if (finallyBlock != null) {
            newTryStatement.append("finally").append(finallyBlock.getText());
        }
        String newStatement = newTryStatement.toString();
        replaceStatementAndShorten(newStatement, tryStatement);
    }
}