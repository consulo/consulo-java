/*
 * Copyright 2000-2017 JetBrains s.r.o.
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
package com.intellij.java.impl.psi.impl.source.resolve.reference.impl;

import com.intellij.java.impl.codeInsight.completion.JavaLookupElementBuilder;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.MethodSignatureBackedByPsiMethod;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.completion.lookup.InsertHandler;
import consulo.language.editor.completion.lookup.InsertionContext;
import consulo.language.editor.completion.lookup.LookupElement;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiReference;
import consulo.language.psi.PsiReferenceBase;
import consulo.language.psi.PsiReferenceProvider;
import consulo.language.util.IncorrectOperationException;
import consulo.language.util.ProcessingContext;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

import static com.intellij.java.analysis.impl.psi.impl.source.resolve.reference.impl.JavaReflectionReferenceUtil.*;

/**
 * @author Pavel.Dolgov
 */
public class JavaLangInvokeHandleReference extends PsiReferenceBase<PsiLiteralExpression> implements InsertHandler<LookupElement> {

  private final PsiExpression myContext;

  public JavaLangInvokeHandleReference(PsiLiteralExpression literal, PsiExpression context) {
    super(literal);
    myContext = context;
  }

  @Override
  public PsiElement bindToElement(PsiElement element) throws IncorrectOperationException {
    return element;
  }

  @Nullable
  @Override
  public PsiElement resolve() {
    Object value = myElement.getValue();
    if (value instanceof String) {
      String name = (String) value;
      String type = getMemberType(myElement);

      if (type != null) {
        ReflectiveClass reflectiveClass = getReflectiveClass(myContext);
        if (reflectiveClass != null) {
          switch (type) {
            case FIND_GETTER:
            case FIND_SETTER:
              return resolveField(name, reflectiveClass.getPsiClass(), JavaLangInvokeHandleReference::isNonStaticField);

            case FIND_STATIC_GETTER:
            case FIND_STATIC_SETTER:
              return resolveField(name, reflectiveClass.getPsiClass(), JavaLangInvokeHandleReference::isStaticField);

            case FIND_VIRTUAL:
              return resolveMethod(name, reflectiveClass.getPsiClass(), JavaLangInvokeHandleReference::isNonStaticMethod);
            case FIND_STATIC:
              return resolveMethod(name, reflectiveClass.getPsiClass(), JavaLangInvokeHandleReference::isStaticMethod);

            case FIND_VAR_HANDLE:
              return resolveField(name, reflectiveClass.getPsiClass(), JavaLangInvokeHandleReference::isNonStaticField);

            case FIND_STATIC_VAR_HANDLE:
              return resolveField(name, reflectiveClass.getPsiClass(), JavaLangInvokeHandleReference::isStaticField);
          }
        }
      }
    }
    return null;
  }

  private static PsiElement resolveField(String name, PsiClass psiClass, Predicate<? super PsiField> filter) {
    PsiField field = psiClass.findFieldByName(name, true);
    return field != null && filter.test(field) ? field : null;
  }

  private static PsiElement resolveMethod(String name, PsiClass psiClass, Predicate<? super PsiMethod> filter) {
    PsiMethod[] methods = psiClass.findMethodsByName(name, true);
    return ContainerUtil.find(methods, filter);
  }

  @Override
  @RequiredReadAction
  public Object[] getVariants() {
    Object value = myElement.getValue();
    if (value instanceof String) {
      String type = getMemberType(myElement);

      if (type != null) {
        ReflectiveClass reflectiveClass = getReflectiveClass(myContext);
        if (reflectiveClass != null) {
          switch (type) {
            case FIND_GETTER:
            case FIND_SETTER:
              return lookupFields(reflectiveClass.getPsiClass(), JavaLangInvokeHandleReference::isNonStaticField);
            case FIND_STATIC_GETTER:
            case FIND_STATIC_SETTER:
              return lookupFields(reflectiveClass.getPsiClass(), JavaLangInvokeHandleReference::isStaticField);

            case FIND_VIRTUAL:
              return lookupMethods(reflectiveClass.getPsiClass(), JavaLangInvokeHandleReference::isNonStaticMethod);
            case FIND_STATIC:
              return lookupMethods(reflectiveClass.getPsiClass(), JavaLangInvokeHandleReference::isStaticMethod);

            case FIND_VAR_HANDLE:
              return lookupFields(reflectiveClass.getPsiClass(), JavaLangInvokeHandleReference::isNonStaticField);
            case FIND_STATIC_VAR_HANDLE:
              return lookupFields(reflectiveClass.getPsiClass(), JavaLangInvokeHandleReference::isStaticField);
          }
        }
      }
    }
    return ArrayUtil.EMPTY_OBJECT_ARRAY;
  }

  private Object[] lookupMethods(PsiClass psiClass, Predicate<? super PsiMethod> filter) {
    return psiClass.getVisibleSignatures().stream().map(MethodSignatureBackedByPsiMethod::getMethod).filter(filter).sorted(Comparator.comparingInt((PsiMethod method) -> getMethodSortOrder
        (method)).thenComparing(PsiMethod::getName)).map(method -> withPriority(JavaLookupElementBuilder.forMethod(method, PsiSubstitutor.EMPTY).withInsertHandler(this), -getMethodSortOrder
        (method))).toArray();
  }

  private Object[] lookupFields(PsiClass psiClass, Predicate<? super PsiField> filter) {
    Set<String> uniqueNames = new HashSet<>();
    return Arrays.stream(psiClass.getAllFields()).filter(field -> field != null && (field.getContainingClass() == psiClass || !field.isPrivate()) && field.getName()
        != null && uniqueNames.add(field.getName())).filter(filter).sorted(Comparator.comparing((PsiField field) -> isPublic(field) ? 0 : 1).thenComparing(PsiField::getName)).map(field ->
        withPriority(JavaLookupElementBuilder.forField(field).withInsertHandler(this), isPublic(field))).toArray();
  }

  private static boolean isNonStaticField(PsiField field) {
    return field != null && !field.isStatic();
  }

  private static boolean isStaticField(PsiField field) {
    return field != null && field.isStatic();
  }

  private static boolean isNonStaticMethod(@Nullable PsiMethod method) {
    return isRegularMethod(method) && !method.isStatic();
  }

  private static boolean isStaticMethod(@Nullable PsiMethod method) {
    return isRegularMethod(method) && method.isStatic();
  }

  @Override
  @RequiredReadAction
  public void handleInsert(InsertionContext context, LookupElement item) {
    Object object = item.getObject();

    if (object instanceof PsiMethod) {
      ReflectiveSignature signature = getMethodSignature((PsiMethod) object);
      if (signature != null) {
        String text = ", " + getMethodTypeExpressionText(signature);
        replaceText(context, text);
      }
    } else if (object instanceof PsiField) {
      PsiField field = (PsiField) object;
      String typeText = getTypeText(field.getType());
      String text = ", " + typeText + ".class";
      replaceText(context, text);
    }
  }

  static class JavaLangInvokeHandleReferenceProvider extends PsiReferenceProvider {
    @Override
    public PsiReference[] getReferencesByElement(PsiElement element, ProcessingContext context) {
      if (element instanceof PsiLiteralExpression) {
        PsiLiteralExpression literal = (PsiLiteralExpression) element;
        if (literal.getValue() instanceof String) {
          PsiElement parent = element.getParent();
          if (parent instanceof PsiExpressionList) {
            PsiExpression[] expressions = ((PsiExpressionList) parent).getExpressions();
            PsiExpression qualifier = expressions.length != 0 ? expressions[0] : null;
            if (qualifier != null) {
              return new PsiReference[]{new JavaLangInvokeHandleReference(literal, qualifier)};
            }
          }
        }
      }
      return PsiReference.EMPTY_ARRAY;
    }
  }
}
