/*
 * Copyright 2006 Sascha Weinreuter
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.java.impl.intelliLang.validation;

import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.psi.*;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.impl.intelliLang.pattern.PatternValidator;
import consulo.language.Language;
import consulo.language.editor.inspection.LocalInspectionTool;
import consulo.language.editor.inspection.ProblemHighlightType;
import consulo.language.editor.inspection.ProblemsHolder;
import consulo.language.editor.rawHighlight.HighlightDisplayLevel;
import consulo.language.inject.advanced.Configuration;
import consulo.language.inject.advanced.InjectorUtils;
import consulo.language.psi.PsiElementVisitor;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import org.jspecify.annotations.Nullable;

@ExtensionImpl
public class UnknownLanguageID extends LocalInspectionTool {

  public HighlightDisplayLevel getDefaultLevel() {
    return HighlightDisplayLevel.ERROR;
  }

  public boolean isEnabledByDefault() {
    return true;
  }

  public LocalizeValue getGroupDisplayName() {
    return PatternValidator.LANGUAGE_INJECTION;
  }

  @Nullable
  @Override
  public Language getLanguage() {
    return JavaLanguage.INSTANCE;
  }

  public LocalizeValue getDisplayName() {
    return LocalizeValue.localizeTODO("Unknown Language ID");
  }

  public PsiElementVisitor buildVisitor(final ProblemsHolder holder, boolean isOnTheFly) {
    return new JavaElementVisitor() {
      final String annotationName = Configuration.getProjectInstance(holder.getProject()).getAdvancedConfiguration().getLanguageAnnotationClass();

      @Override
      public void visitNameValuePair(PsiNameValuePair valuePair) {
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiAnnotation annotation = PsiTreeUtil.getParentOfType(valuePair, PsiAnnotation.class);
        if (annotation != null) {
          //noinspection UnnecessaryFinalOnLocalVariableOrParameter
String qualifiedName = annotation.getQualifiedName();
          if (annotationName.equals(qualifiedName)) {
            //noinspection UnnecessaryFinalOnLocalVariableOrParameter
String name = valuePair.getName();
            if (name == null || "value".equals(name)) {
              //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiAnnotationMemberValue value = valuePair.getValue();
              if (value instanceof PsiExpression) {
                //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression expression = (PsiExpression)value;
                //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Object id = JavaPsiFacade.getInstance(expression.getProject()).
                  getConstantEvaluationHelper().computeConstantExpression(expression);
                if (id instanceof String) {
                  //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Language language = InjectorUtils.getLanguageByString((String)id);
                  if (language == null) {
                    holder.registerProblem(expression, "Unknown language '" + id + "'", ProblemHighlightType.LIKE_UNKNOWN_SYMBOL);
                  }
                }
              }
            }
          }
        }
      }
    };
  }

  public String getShortName() {
    return "UnknownLanguage";
  }
}
