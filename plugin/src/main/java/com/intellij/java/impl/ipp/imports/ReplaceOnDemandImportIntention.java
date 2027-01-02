/*
 * Copyright 2006 Bas Leijdekkers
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
package com.intellij.java.impl.ipp.imports;

import com.intellij.java.impl.ipp.base.Intention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.ClassUtil;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiManager;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@ExtensionImpl
public class ReplaceOnDemandImportIntention extends Intention {
    @Override
    public String getId() {
        return "java.ReplaceOnDemandImportIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupDeclaration()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.replaceOnDemandImportDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.replaceOnDemandImportBefore(),
            JavaIntentionLocalize.replaceOnDemandImportAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.replaceOnDemandImportIntentionName();
    }

    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new OnDemandImportPredicate();
    }

    @Override
    protected void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiImportStatementBase importStatementBase =
            (PsiImportStatementBase) element;
        if (importStatementBase instanceof PsiImportStatement) {
            PsiImportStatement importStatement =
                (PsiImportStatement) importStatementBase;
            PsiJavaFile javaFile =
                (PsiJavaFile) importStatement.getContainingFile();
            PsiClass[] classes = javaFile.getClasses();
            String qualifiedName = importStatement.getQualifiedName();
            ClassCollector visitor = new ClassCollector(qualifiedName);
            for (PsiClass aClass : classes) {
                aClass.accept(visitor);
            }
            PsiClass[] importedClasses = visitor.getImportedClasses();
            Arrays.sort(importedClasses, new PsiClassComparator());
            PsiManager manager = importStatement.getManager();
            PsiElementFactory factory = JavaPsiFacade.getInstance(manager.getProject()).getElementFactory();
            PsiElement importList = importStatement.getParent();
            for (PsiClass importedClass : importedClasses) {
                PsiImportStatement newImportStatement =
                    factory.createImportStatement(importedClass);
                importList.add(newImportStatement);
            }
            importStatement.delete();
        }
        else if (importStatementBase instanceof PsiImportStaticStatement) {
            // do something else
        }
    }

    private static class ClassCollector extends JavaRecursiveElementWalkingVisitor {

        private final String importedPackageName;
        private final Set<PsiClass> importedClasses = new HashSet();

        ClassCollector(String importedPackageName) {
            this.importedPackageName = importedPackageName;
        }

        @Override
        public void visitReferenceElement(
            PsiJavaCodeReferenceElement reference) {
            super.visitReferenceElement(reference);
            if (reference.isQualified()) {
                return;
            }
            PsiElement element = reference.resolve();
            if (!(element instanceof PsiClass)) {
                return;
            }
            PsiClass aClass = (PsiClass) element;
            String qualifiedName = aClass.getQualifiedName();
            String packageName =
                ClassUtil.extractPackageName(qualifiedName);
            if (!importedPackageName.equals(packageName)) {
                return;
            }
            importedClasses.add(aClass);
        }

        public PsiClass[] getImportedClasses() {
            return importedClasses.toArray(new PsiClass[importedClasses.size()]);
        }
    }

    private static final class PsiClassComparator
        implements Comparator<PsiClass> {

        @Override
        public int compare(PsiClass class1, PsiClass class2) {
            String qualifiedName1 = class1.getQualifiedName();
            String qualifiedName2 = class2.getQualifiedName();
            if (qualifiedName1 == null) {
                return -1;
            }
            return qualifiedName1.compareTo(qualifiedName2);
        }
    }
}