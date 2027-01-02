/*
 * Copyright 2000-2009 JetBrains s.r.o.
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

/*
 * @author ven
 */
package com.intellij.java.impl.codeInsight.intention.impl;

import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.impl.psi.impl.source.tree.java.PsiReferenceExpressionImpl;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.InheritanceUtil;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.intention.ElementIntentionTool;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.util.dataholder.Key;
import consulo.util.lang.Comparing;
import org.jspecify.annotations.Nullable;

import java.util.List;

@ExtensionImpl
public class AddSingleMemberStaticImportAction extends ElementIntentionTool {
  private static final Logger LOG = Logger.getInstance(AddSingleMemberStaticImportAction.class);
  private static final Key<PsiElement> TEMP_REFERENT_USER_DATA = new Key<PsiElement>("TEMP_REFERENT_USER_DATA");

  @Override
  public String getId() {
    return "java.AddSingleMemberStaticImportAction";
  }

  @Override
  public Language getLanguage() {
    return JavaLanguage.INSTANCE;
  }

  @Override
  public LocalizeValue[] getGroupPath() {
    return new LocalizeValue[]{JavaIntentionLocalize.groupImports()};
  }

  @Override
  public LocalizeValue getDescription() {
    return JavaIntentionLocalize.addSingleMemberStaticImportDescription();
  }

  @Override
  public List<IntentionExample> getExamples() {
    return List.of(new IntentionExample(
      JavaFileType.INSTANCE,
      JavaIntentionLocalize.addSingleMemberStaticImportBefore(),
      JavaIntentionLocalize.addSingleMemberStaticImportAfter()
    ));
  }

  @Override
  public LocalizeValue getName() {
    return CodeInsightLocalize.intentionAddSingleMemberStaticImportFamily();
  }

  /**
   * Allows to check if it's possible to perform static import for the target element.
   *
   * @param element     target element that is static import candidate
   * @return            not-null qualified name of the class which method may be statically imported if any; <code>null</code> otherwise
   */
  @Nullable
  @RequiredReadAction
  public static String getStaticImportClass(PsiElement element) {
    if (!PsiUtil.isLanguageLevel5OrHigher(element)) return null;
    if (element instanceof PsiIdentifier) {
      PsiElement parent = element.getParent();
      if (parent instanceof PsiMethodReferenceExpression) return null;
      if (parent instanceof PsiJavaCodeReferenceElement refExpr && refExpr.getQualifier() != null) {
        if (PsiTreeUtil.getParentOfType(parent, PsiImportList.class) != null) return null;
        if (checkParameterizedReference(refExpr)) return null;
        PsiElement resolved = refExpr.resolve();
        if (resolved instanceof PsiMember member && member.hasModifierProperty(PsiModifier.STATIC)) {
          PsiClass aClass = getResolvedClass(element, member);
          if (aClass != null && !PsiTreeUtil.isAncestor(aClass, element, true) && !aClass.hasModifierProperty(PsiModifier.PRIVATE)) {
            if (findExistingImport(element.getContainingFile(), aClass, refExpr.getReferenceName()) == null) {
              String qName = aClass.getQualifiedName();
              if (qName != null && !Comparing.strEqual(qName, aClass.getName())) {
                return qName + "." + refExpr.getReferenceName();
              }
            }
          }
        }
      }
    }

    return null;
  }

  private static PsiImportStatementBase findExistingImport(PsiFile file, PsiClass aClass, String refName) {
    if (file instanceof PsiJavaFile javaFile) {
      PsiImportList importList = javaFile.getImportList();
      if (importList != null) {
        for (PsiImportStaticStatement staticStatement : importList.getImportStaticStatements()) {
          if (staticStatement.isOnDemand()) {
            if (staticStatement.resolveTargetClass() == aClass) {
              return staticStatement;
            }
          }
        }

        PsiImportStatementBase importStatement = importList.findSingleImportStatement(refName);
        PsiElement resolve = importStatement != null ? importStatement.resolve() : null;
        if (resolve instanceof PsiMember member && member.getContainingClass() == aClass) {
          return importStatement;
        }
      }
    }
    return null;
  }

  @RequiredReadAction
  private static boolean checkParameterizedReference(PsiJavaCodeReferenceElement refExpr) {
    PsiReferenceParameterList parameterList = refExpr instanceof PsiReferenceExpression ? refExpr.getParameterList() : null;
    return parameterList != null && parameterList.getFirstChild() != null;
  }

  @Nullable
  private static PsiClass getResolvedClass(PsiElement element, PsiMember resolved) {
    PsiClass aClass = resolved.getContainingClass();
    if (aClass != null && !PsiUtil.isAccessible(aClass, element, null)) {
      PsiElement qualifier = ((PsiJavaCodeReferenceElement)element.getParent()).getQualifier();
      if (qualifier instanceof PsiReferenceExpression referenceExpression) {
        PsiElement qResolved = referenceExpression.resolve();
        if (qResolved instanceof PsiVariable qVariable) {
          aClass = PsiUtil.resolveClassInClassTypeOnly(qVariable.getType());
        }
      }
    }
    return aClass;
  }

  @Override
  @RequiredReadAction
  protected @Nullable LocalizeValue getFixName(IntentionContext context, PsiElement element) {
    String classQName = getStaticImportClass(element);
    return classQName == null ? null : CodeInsightLocalize.intentionAddSingleMemberStaticImportText(classQName);
  }

  public static void invoke(PsiFile file, PsiElement element) {
    if (!FileModificationService.getInstance().prepareFileForWrite(file)) return;

    PsiJavaCodeReferenceElement refExpr = (PsiJavaCodeReferenceElement)element.getParent();
    PsiElement resolved = refExpr.resolve();
    String referenceName = refExpr.getReferenceName();
    bindAllClassRefs(file, resolved, referenceName, resolved != null ? getResolvedClass(element, (PsiMember)resolved) : null);
  }

  public static void bindAllClassRefs(
    PsiFile file,
    PsiElement resolved,
    final String referenceName,
    final PsiClass resolvedClass
  ) {
    file.accept(new JavaRecursiveElementWalkingVisitor() {
      @Override
      public void visitReferenceElement(PsiJavaCodeReferenceElement reference) {
        super.visitReferenceElement(reference);

        if (referenceName != null && referenceName.equals(reference.getReferenceName())) {
          PsiElement resolved = reference.resolve();
          if (resolved != null) {
            reference.putUserData(TEMP_REFERENT_USER_DATA, resolved);
          }
        }
      }
    });

    if (resolved != null && findExistingImport(file, resolvedClass, referenceName) == null) {
      PsiReferenceExpressionImpl.bindToElementViaStaticImport(resolvedClass, referenceName, ((PsiJavaFile)file).getImportList());
    }

    file.accept(new JavaRecursiveElementVisitor() {
      @Override
      public void visitImportList(PsiImportList list) {
      }

      @Override
      @RequiredReadAction
      public void visitReferenceElement(PsiJavaCodeReferenceElement reference) {
        try {
          if (checkParameterizedReference(reference)) return;

          if (referenceName.equals(reference.getReferenceName()) && !(reference instanceof PsiMethodReferenceExpression)) {
            PsiElement qualifierExpression = reference.getQualifier();
            PsiElement referent = reference.getUserData(TEMP_REFERENT_USER_DATA);
            if (!reference.isQualified()) {
              if (referent instanceof PsiMember member && referent != reference.resolve()) {
                PsiElementFactory factory = JavaPsiFacade.getInstance(reference.getProject()).getElementFactory();
                try {
                  PsiClass containingClass = member.getContainingClass();
                  if (containingClass != null) {
                    PsiReferenceExpression copy =
                      (PsiReferenceExpression)factory.createExpressionFromText("A." + reference.getReferenceName(), null);
                    reference = (PsiReferenceExpression)reference.replace(copy);
                    ((PsiReferenceExpression)reference.getQualifier()).bindToElement(containingClass);
                  }
                }
                catch (IncorrectOperationException e) {
                  LOG.error (e);
                }
              }
              reference.putUserData(TEMP_REFERENT_USER_DATA, null);
            } else {
              if (qualifierExpression instanceof PsiJavaCodeReferenceElement codeReference) {
                PsiElement aClass = codeReference.resolve();
                if (aClass instanceof PsiVariable variable) {
                  aClass = PsiUtil.resolveClassInClassTypeOnly(variable.getType());
                }
                if (aClass instanceof PsiClass psiClass && InheritanceUtil.isInheritorOrSelf(psiClass, resolvedClass, true)) {
                  boolean foundMemberByName = false;
                  if (referent instanceof PsiMember member) {
                    String memberName = member.getName();
                    PsiClass containingClass = PsiTreeUtil.getParentOfType(reference, PsiClass.class);
                    if (containingClass != null) {
                      foundMemberByName |= containingClass.findFieldByName(memberName, true) != null;
                      foundMemberByName |= containingClass.findMethodsByName(memberName, true).length > 0;
                    }
                  }
                  if (!foundMemberByName) {
                    try {
                      qualifierExpression.delete();
                    }
                    catch (IncorrectOperationException e) {
                      LOG.error(e);
                    }
                  }
                }
              }
            }
            reference.putUserData(TEMP_REFERENT_USER_DATA, null);
          }
        }
        finally {
          super.visitReferenceElement(reference);
        }
      }
    });
  }

  @Override
  protected void applyFix(IntentionContext context, PsiElement element) {
    invoke(element.getContainingFile(), element);
  }
}
