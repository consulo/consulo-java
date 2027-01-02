/*
 * Copyright 2007-2012 Bas Leijdekkers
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
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;

import java.util.List;

@ExtensionImpl
public class ConvertCatchToThrowsIntention extends Intention {
    @Override
    public String getId() {
        return "java.ConvertCatchToThrowsIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupOther()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.convertCatchToThrowsDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.convertCatchToThrowsBefore(),
            JavaIntentionLocalize.convertCatchToThrowsAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.convertCatchToThrowsIntentionName();
    }

    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new ConvertCatchToThrowsPredicate();
    }

    @Override
    protected void processIntention(PsiElement element) throws IncorrectOperationException {
        PsiCatchSection catchSection = (PsiCatchSection) element.getParent();
        PsiMethod method = PsiTreeUtil.getParentOfType(catchSection, PsiMethod.class);
        if (method == null) {
            return;
        }
        // todo warn if method implements or overrides some base method
        //             Warning
        // "Method xx() of class XX implements/overrides method of class
        // YY. Do you want to modify the base method?"
        //                                             [Yes][No][Cancel]
        PsiReferenceList throwsList = method.getThrowsList();
        PsiType catchType = catchSection.getCatchType();
        addToThrowsList(throwsList, catchType);
        PsiTryStatement tryStatement = catchSection.getTryStatement();
        PsiCatchSection[] catchSections = tryStatement.getCatchSections();
        if (catchSections.length > 1 || tryStatement.getResourceList() != null) {
            catchSection.delete();
        }
        else {
            PsiCodeBlock tryBlock = tryStatement.getTryBlock();
            if (tryBlock == null) {
                return;
            }
            PsiElement first = tryBlock.getFirstBodyElement();
            PsiElement last = tryBlock.getLastBodyElement();
            if (first != null && last != null) {
                tryStatement.getParent().addRangeAfter(first, last, tryStatement);
            }
            tryStatement.delete();
        }
    }

    private static void addToThrowsList(PsiReferenceList throwsList, PsiType catchType) {
        if (catchType instanceof PsiClassType) {
            PsiClassType classType = (PsiClassType) catchType;
            PsiClassType[] types = throwsList.getReferencedTypes();
            for (PsiClassType type : types) {
                if (catchType.equals(type)) {
                    return;
                }
            }
            Project project = throwsList.getProject();
            PsiElementFactory factory = JavaPsiFacade.getElementFactory(project);
            PsiJavaCodeReferenceElement referenceElement = factory.createReferenceElementByType(classType);
            throwsList.add(referenceElement);
        }
        else if (catchType instanceof PsiDisjunctionType) {
            PsiDisjunctionType disjunctionType = (PsiDisjunctionType) catchType;
            List<PsiType> disjunctions = disjunctionType.getDisjunctions();
            for (PsiType disjunction : disjunctions) {
                addToThrowsList(throwsList, disjunction);
            }
        }
    }
}