/*
 * Copyright 2003-2012 Dave Griffith, Bas Leijdekkers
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
package com.intellij.java.impl.ipp.fqnames;

import com.intellij.java.impl.ig.style.UnnecessaryFullyQualifiedNameInspection;
import com.intellij.java.impl.ipp.base.Intention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.impl.ipp.psiutils.HighlightUtil;
import com.intellij.java.impl.ipp.psiutils.ImportUtils;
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
import consulo.logging.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * @see UnnecessaryFullyQualifiedNameInspection
 */
@ExtensionImpl
public class ReplaceFullyQualifiedNameWithImportIntention extends Intention {
    @Override
    public String getId() {
        return "java.ReplaceFullyQualifiedNameWithImportIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupDeclaration()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.replaceFullyQualifiedNameWithImportDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.replaceFullyQualifiedNameWithImportBefore(),
            JavaIntentionLocalize.replaceFullyQualifiedNameWithImportAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.replaceFullyQualifiedNameWithImportIntentionName();
    }

    @Override
    public PsiElementPredicate getElementPredicate() {
        return new FullyQualifiedNamePredicate();
    }

    @Override
    public void processIntention(PsiElement element) {
        PsiJavaCodeReferenceElement reference = (PsiJavaCodeReferenceElement) element;
        PsiElement target = reference.resolve();
        if (!(target instanceof PsiClass)) {
            PsiElement parent = reference.getParent();
            while (parent instanceof PsiJavaCodeReferenceElement) {
                reference = (PsiJavaCodeReferenceElement) parent;
                target = reference.resolve();
                if (target instanceof PsiClass) {
                    break;
                }
                parent = parent.getParent();
            }
        }
        if (!(target instanceof PsiClass)) {
            return;
        }
        PsiClass aClass = (PsiClass) target;
        String qualifiedName = aClass.getQualifiedName();
        if (qualifiedName == null) {
            return;
        }
        PsiJavaFile file =
            PsiTreeUtil.getParentOfType(reference, PsiJavaFile.class);
        if (file == null) {
            return;
        }
        ImportUtils.addImportIfNeeded(aClass, reference);
        String fullyQualifiedText = reference.getText();
        QualificationRemover qualificationRemover = new QualificationRemover(fullyQualifiedText);
        file.accept(qualificationRemover);
        Collection<PsiJavaCodeReferenceElement> shortenedElements = qualificationRemover.getShortenedElements();
        HighlightUtil.highlightElements(shortenedElements);
    }

    private static class QualificationRemover extends JavaRecursiveElementWalkingVisitor {

        private final String fullyQualifiedText;
        private final List<PsiJavaCodeReferenceElement> shortenedElements = new ArrayList();

        QualificationRemover(String fullyQualifiedText) {
            this.fullyQualifiedText = fullyQualifiedText;
        }

        public Collection<PsiJavaCodeReferenceElement> getShortenedElements() {
            return Collections.unmodifiableCollection(shortenedElements);
        }

        @Override
        public void visitReferenceElement(PsiJavaCodeReferenceElement reference) {
            super.visitReferenceElement(reference);
            PsiElement parent = reference.getParent();
            if (parent instanceof PsiImportStatement) {
                return;
            }
            String text = reference.getText();
            if (!text.equals(fullyQualifiedText)) {
                return;
            }
            PsiElement qualifier = reference.getQualifier();
            if (qualifier == null) {
                return;
            }
            try {
                qualifier.delete();
            }
            catch (IncorrectOperationException e) {
                Class<? extends QualificationRemover> aClass = getClass();
                String className = aClass.getName();
                Logger logger = Logger.getInstance(className);
                logger.error(e);
            }
            shortenedElements.add(reference);
        }
    }
}