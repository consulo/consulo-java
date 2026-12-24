/*
 * Copyright 2003-2007 Dave Griffith, Bas Leijdekkers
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
package com.intellij.java.impl.ig.classlayout;

import com.intellij.java.indexing.search.searches.ClassInheritorsSearch;
import com.intellij.java.language.psi.*;
import com.siyeh.ig.BaseInspection;
import com.siyeh.ig.BaseInspectionVisitor;
import com.siyeh.ig.InspectionGadgetsFix;
import com.siyeh.localize.InspectionGadgetsLocalize;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.content.scope.SearchScope;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiManager;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

@ExtensionImpl
public class ClassMayBeInterfaceInspection extends BaseInspection {
    @Override
    public LocalizeValue getDisplayName() {
        return InspectionGadgetsLocalize.classMayBeInterfaceDisplayName();
    }

    @Override
    protected String buildErrorString(Object... infos) {
        return InspectionGadgetsLocalize.classMayBeInterfaceProblemDescriptor().get();
    }

    @Override
    protected InspectionGadgetsFix buildFix(Object... infos) {
        return new ClassMayBeInterfaceFix();
    }

    private static class ClassMayBeInterfaceFix extends InspectionGadgetsFix {
        @Override
        public LocalizeValue getName() {
            return InspectionGadgetsLocalize.classMayBeInterfaceConvertQuickfix();
        }

        @Override
        @RequiredReadAction
        public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
            return IntentionPreviewInfo.EMPTY;
        }

        @Override
        @RequiredReadAction
        public void doFix(Project project, ProblemDescriptor descriptor) throws IncorrectOperationException {
            PsiIdentifier classNameIdentifier = (PsiIdentifier) descriptor.getPsiElement();
            PsiClass interfaceClass = (PsiClass) classNameIdentifier.getParent();
            moveSubClassExtendsToImplements(interfaceClass);
            changeClassToInterface(interfaceClass);
            moveImplementsToExtends(interfaceClass);
        }

        @RequiredReadAction
        private static void changeClassToInterface(PsiClass aClass)
            throws IncorrectOperationException {
            PsiIdentifier nameIdentifier = aClass.getNameIdentifier();
            if (nameIdentifier == null) {
                return;
            }
            PsiKeyword classKeyword = PsiTreeUtil.getPrevSiblingOfType(nameIdentifier, PsiKeyword.class);
            PsiManager manager = aClass.getManager();
            PsiElementFactory factory = JavaPsiFacade.getInstance(manager.getProject()).getElementFactory();
            PsiKeyword interfaceKeyword = factory.createKeyword(PsiKeyword.INTERFACE);
            if (classKeyword == null) {
                return;
            }
            PsiModifierList modifierList = aClass.getModifierList();
            if (modifierList != null) {
                modifierList.setModifierProperty(PsiModifier.ABSTRACT, false);
                modifierList.setModifierProperty(PsiModifier.FINAL, false);
            }
            classKeyword.replace(interfaceKeyword);
        }

        private static void moveImplementsToExtends(PsiClass anInterface)
            throws IncorrectOperationException {
            PsiReferenceList extendsList = anInterface.getExtendsList();
            if (extendsList == null) {
                return;
            }
            PsiReferenceList implementsList = anInterface.getImplementsList();
            if (implementsList == null) {
                return;
            }
            PsiJavaCodeReferenceElement[] referenceElements = implementsList.getReferenceElements();
            for (PsiJavaCodeReferenceElement referenceElement : referenceElements) {
                extendsList.add(referenceElement);
                referenceElement.delete();
            }
        }

        private static void moveSubClassExtendsToImplements(PsiClass oldClass)
            throws IncorrectOperationException {
            PsiElementFactory elementFactory = JavaPsiFacade.getInstance(oldClass.getProject()).getElementFactory();
            PsiJavaCodeReferenceElement classReference = elementFactory.createClassReferenceElement(oldClass);
            SearchScope searchScope = oldClass.getUseScope();
            for (PsiClass inheritor : ClassInheritorsSearch.search(oldClass, searchScope, false)) {
                PsiReferenceList extendsList = inheritor.getExtendsList();
                if (extendsList == null) {
                    continue;
                }
                PsiReferenceList implementsList = inheritor.getImplementsList();
                moveReference(extendsList, implementsList, classReference);
            }
        }

        private static void moveReference(
            PsiReferenceList source,
            @Nullable PsiReferenceList target,
            PsiJavaCodeReferenceElement reference
        ) throws IncorrectOperationException {
            PsiJavaCodeReferenceElement[] sourceReferences = source.getReferenceElements();
            String fqName = reference.getQualifiedName();
            for (PsiJavaCodeReferenceElement sourceReference : sourceReferences) {
                String implementsReferenceFqName = sourceReference.getQualifiedName();
                if (fqName.equals(implementsReferenceFqName)) {
                    if (target != null) {
                        target.add(sourceReference);
                    }
                    sourceReference.delete();
                }
            }
        }
    }

    @Override
    public BaseInspectionVisitor buildVisitor() {
        return new ClassMayBeInterfaceVisitor();
    }

    private static class ClassMayBeInterfaceVisitor extends BaseInspectionVisitor {
        @Override
        public void visitClass(PsiClass aClass) {
            // no call to super, so that it doesn't drill down to inner classes
            if (aClass.isInterface() || aClass.isAnnotationType() || aClass.isEnum()
                || aClass instanceof PsiTypeParameter || aClass instanceof PsiAnonymousClass
                || !mayBeInterface(aClass)) {
                return;
            }
            registerClassError(aClass);
        }

        public static boolean mayBeInterface(PsiClass aClass) {
            PsiReferenceList extendsList = aClass.getExtendsList();
            if (extendsList != null) {
                PsiJavaCodeReferenceElement[] extendsElements = extendsList.getReferenceElements();
                if (extendsElements.length > 0) {
                    return false;
                }
            }
            PsiClassInitializer[] initializers = aClass.getInitializers();
            return initializers.length <= 0
                && allMethodsPublicAbstract(aClass)
                && allFieldsPublicStaticFinal(aClass)
                && allInnerClassesPublic(aClass);
        }

        private static boolean allFieldsPublicStaticFinal(PsiClass aClass) {
            boolean allFieldsStaticFinal = true;
            PsiField[] fields = aClass.getFields();
            for (PsiField field : fields) {
                if (!(field.isPublic() && field.isStatic() && field.isFinal())) {
                    allFieldsStaticFinal = false;
                }
            }
            return allFieldsStaticFinal;
        }

        private static boolean allMethodsPublicAbstract(PsiClass aClass) {
            PsiMethod[] methods = aClass.getMethods();
            for (PsiMethod method : methods) {
                if (!(method.isPublic() && method.isAbstract())) {
                    return false;
                }
            }
            return true;
        }

        private static boolean allInnerClassesPublic(PsiClass aClass) {
            PsiClass[] innerClasses = aClass.getInnerClasses();
            for (PsiClass innerClass : innerClasses) {
                if (!innerClass.isPublic()) {
                    return false;
                }
            }
            return true;
        }
    }
}
