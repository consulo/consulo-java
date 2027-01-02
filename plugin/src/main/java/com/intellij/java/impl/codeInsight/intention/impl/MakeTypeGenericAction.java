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
package com.intellij.java.impl.codeInsight.intention.impl;

import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiUtil;
import com.intellij.java.language.psi.util.TypeConversionUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.ElementIntentionTool;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 *  @author dsl
 */
@ExtensionImpl
public class MakeTypeGenericAction extends ElementIntentionTool {

  @Override
  public String getId() {
    return "java.MakeTypeGenericAction";
  }

  @Override
  public Language getLanguage() {
    return JavaLanguage.INSTANCE;
  }

  @Override
  public LocalizeValue[] getGroupPath() {
    return new LocalizeValue[]{JavaIntentionLocalize.groupDeclaration()};
  }

  @Override
  public LocalizeValue getDescription() {
    return JavaIntentionLocalize.makeTypeGenericDescription();
  }

  @Override
  public List<IntentionExample> getExamples() {
    return List.of(new IntentionExample(
      JavaFileType.INSTANCE,
      JavaIntentionLocalize.makeTypeGenericBefore(),
      JavaIntentionLocalize.makeTypeGenericAfter()
    ));
  }

  @Override
  public LocalizeValue getName() {
    return CodeInsightLocalize.intentionMakeTypeGenericFamily();
  }

  @Override
  @RequiredReadAction
  protected @Nullable LocalizeValue getFixName(IntentionContext context, PsiElement element) {
    Pair<PsiVariable, PsiType> pair =
      PsiUtil.isLanguageLevel5OrHigher(element) && element.isWritable() ? findVariable(element) : null;
    return pair == null ? null : CodeInsightLocalize.intentionMakeTypeGenericText(pair.first.getName(), pair.second.getCanonicalText());
  }

  @RequiredReadAction
  private static @Nullable Pair<PsiVariable, PsiType> findVariable(PsiElement element) {
    PsiVariable variable = null;
    PsiElement elementParent = element.getParent();
    if (element instanceof PsiIdentifier) {
      if (elementParent instanceof PsiVariable psiVariable) {
        variable = psiVariable;
      }
    }
    else if (element instanceof PsiJavaToken token) {
      if (token.getTokenType() != JavaTokenType.EQ) return null;
      if (elementParent instanceof PsiVariable psiVariable) {
        variable = psiVariable;
      }
    }
    if (variable == null) return null;
    PsiExpression initializer = variable.getInitializer();
    if (initializer == null) return null;
    PsiType variableType = variable.getType();
    PsiType initializerType = initializer.getType();
    if (!(variableType instanceof PsiClassType)) return null;
    PsiClassType variableClassType = (PsiClassType) variableType;
    if (!variableClassType.isRaw()) return null;
    if (!(initializerType instanceof PsiClassType)) return null;
    PsiClassType initializerClassType = (PsiClassType) initializerType;
    if (initializerClassType.isRaw()) return null;
    PsiClassType.ClassResolveResult variableResolveResult = variableClassType.resolveGenerics();
    PsiClassType.ClassResolveResult initializerResolveResult = initializerClassType.resolveGenerics();
    if (initializerResolveResult.getElement() == null) return null;
    PsiClass variableResolved = variableResolveResult.getElement();
    PsiSubstitutor targetSubstitutor = TypeConversionUtil.getClassSubstitutor(variableResolved, initializerResolveResult.getElement(), initializerResolveResult.getSubstitutor());
    if (targetSubstitutor == null) return null;
    PsiType type = JavaPsiFacade.getInstance(variable.getProject()).getElementFactory().createType(variableResolved, targetSubstitutor);
    if (variableType.equals(type)) return null;
    return Pair.create(variable, type);
  }

  @Override
  @RequiredUIAccess
  protected void applyFix(IntentionContext context, PsiElement element) {
    Pair<PsiVariable, PsiType> pair = findVariable(element);
    if (pair == null) return;
    PsiVariable variable = pair.getFirst();
    PsiType type = pair.getSecond();

    variable.getTypeElement().replace(JavaPsiFacade.getInstance(variable.getProject()).getElementFactory().createTypeElement(type));
  }
}
