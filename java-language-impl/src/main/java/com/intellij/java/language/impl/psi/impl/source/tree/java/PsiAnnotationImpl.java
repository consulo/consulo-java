/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package com.intellij.java.language.impl.psi.impl.source.tree.java;

import com.intellij.java.language.impl.psi.impl.PsiImplUtil;
import com.intellij.java.language.impl.psi.impl.java.stubs.JavaStubElementTypes;
import com.intellij.java.language.impl.psi.impl.java.stubs.PsiAnnotationStub;
import com.intellij.java.language.impl.psi.impl.source.JavaStubPsiElement;
import com.intellij.java.language.impl.psi.impl.source.PsiClassReferenceType;
import com.intellij.java.language.impl.psi.impl.source.tree.JavaSharedImplUtil;
import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.ast.ASTNode;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiElementVisitor;
import consulo.language.psi.meta.MetaDataService;
import consulo.language.psi.meta.PsiMetaData;
import consulo.language.psi.meta.PsiMetaOwner;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.project.Project;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.function.BiFunction;

/**
 * @author ven
 */
public class PsiAnnotationImpl extends JavaStubPsiElement<PsiAnnotationStub> implements PsiAnnotation, PsiMetaOwner {
    private static final BiFunction<Project, String, PsiAnnotation> ANNOTATION_CREATOR =
        (project, text) -> JavaPsiFacade.getInstance(project).getElementFactory().createAnnotationFromText(text, null);

    public PsiAnnotationImpl(PsiAnnotationStub stub) {
        super(stub, JavaStubElementTypes.ANNOTATION);
    }

    public PsiAnnotationImpl(ASTNode node) {
        super(node);
    }

    @Override
    @RequiredReadAction
    public PsiJavaCodeReferenceElement getNameReferenceElement() {
        PsiAnnotationStub stub = getStub();
        return PsiTreeUtil.getChildOfType(stub != null ? stub.getPsiElement() : this, PsiJavaCodeReferenceElement.class);
    }

    @RequiredReadAction
    private @Nullable String getShortName() {
        PsiAnnotationStub stub = getStub();
        if (stub != null) {
            return getAnnotationShortName(stub.getText());
        }

        PsiJavaCodeReferenceElement nameRef = getNameReferenceElement();
        return nameRef == null ? null : nameRef.getReferenceName();
    }

    public static String getAnnotationShortName(String annoText) {
        int at = annoText.indexOf('@');
        int paren = annoText.indexOf('(');
        String qualified = PsiNameHelper.getQualifiedClassName(annoText.substring(at + 1, paren > 0 ? paren : annoText.length()), true);
        return StringUtil.getShortName(qualified);
    }

    @Override
    @RequiredReadAction
    public PsiAnnotationMemberValue findAttributeValue(String attributeName) {
        return PsiImplUtil.findAttributeValue(this, attributeName);
    }

    @Override
    public @Nullable PsiAnnotationMemberValue findDeclaredAttributeValue(String attributeName) {
        return PsiImplUtil.findDeclaredAttributeValue(this, attributeName);
    }

    @Override
    public @Nullable PsiAnnotationMemberValue findDeclaredAttributeDetachedValue(@Nullable String attributeName) {
        return PsiImplUtil.findDeclaredAttributeDetachedValue(this, attributeName);
    }

    @Override
    @RequiredReadAction
    public <T extends PsiAnnotationMemberValue> T setDeclaredAttributeValue(String attributeName, @Nullable T value) {
        @SuppressWarnings("unchecked") T t = (T) PsiImplUtil.setDeclaredAttributeValue(this, attributeName, value, ANNOTATION_CREATOR);
        return t;
    }

    @Override
    public String toString() {
        return "PsiAnnotation";
    }

    @Override
    @RequiredReadAction
    public PsiAnnotationParameterList getParameterList() {
        return getRequiredStubOrPsiChild(JavaStubElementTypes.ANNOTATION_PARAMETER_LIST);
    }

    @Override
    @RequiredReadAction
    public @Nullable String getQualifiedName() {
        PsiJavaCodeReferenceElement nameRef = getNameReferenceElement();
        if (nameRef == null) {
            return null;
        }
        return nameRef.getCanonicalText();
    }

    @Override
    public final void accept(PsiElementVisitor visitor) {
        if (visitor instanceof JavaElementVisitor javaElementVisitor) {
            javaElementVisitor.visitAnnotation(this);
        }
        else {
            visitor.visitElement(this);
        }
    }

    @Override
    public PsiMetaData getMetaData() {
        return MetaDataService.getInstance().getMeta(this);
    }

    @Override
    @RequiredReadAction
    public boolean hasQualifiedName(String qualifiedName) {
        return StringUtil.getShortName(qualifiedName).equals(getShortName()) && PsiAnnotation.super.hasQualifiedName(qualifiedName);
    }

    @Override
    @RequiredReadAction
    public @Nullable PsiAnnotationOwner getOwner() {
        PsiElement parent = getParent();

        if (parent instanceof PsiAnnotationOwner annoOwner) {
            return annoOwner;
        }

        if (parent instanceof PsiNewExpression newExpr) {
            return newExpr.getOwner(this);
        }

        if (parent instanceof PsiReferenceExpression refExpr) {
            if (parent.getParent() instanceof PsiMethodReferenceExpression) {
                return new PsiClassReferenceType(refExpr, null);
            }
        }
        else if (parent instanceof PsiJavaCodeReferenceElement codeRef) {
            PsiElement ctx = PsiTreeUtil.skipParentsOfType(parent, PsiJavaCodeReferenceElement.class);
            if (ctx instanceof PsiReferenceList
                || ctx instanceof PsiNewExpression
                || ctx instanceof PsiTypeElement
                || ctx instanceof PsiAnonymousClass) {
                return new PsiClassReferenceType(codeRef, null);
            }
        }

        PsiTypeElement typeElement = null;
        PsiElement anchor = null;
        if (parent instanceof PsiMethod method) {
            typeElement = method.getReturnTypeElement();
            anchor = method.getParameterList();
        }
        else if (parent instanceof PsiField || parent instanceof PsiParameter || parent instanceof PsiLocalVariable) {
            PsiVariable variable = (PsiVariable) parent;
            typeElement = variable.getTypeElement();
            anchor = variable.getNameIdentifier();
        }
        if (typeElement != null && anchor != null) {
            return JavaSharedImplUtil.getType(typeElement, anchor, this);
        }

        return null;
    }
}
