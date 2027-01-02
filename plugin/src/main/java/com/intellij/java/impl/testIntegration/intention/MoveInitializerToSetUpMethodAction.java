/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package com.intellij.java.impl.testIntegration.intention;

import com.intellij.java.impl.codeInsight.intention.impl.BaseMoveInitializerToMethodAction;
import com.intellij.java.impl.testIntegration.TestIntegrationUtils;
import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.codeInsight.TestFrameworks;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.testIntegration.JavaTestFramework;
import com.intellij.java.language.testIntegration.TestFramework;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.codeEditor.Editor;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * @author cdr
 */
@ExtensionImpl
public class MoveInitializerToSetUpMethodAction extends BaseMoveInitializerToMethodAction {
  private static final Logger LOG = Logger.getInstance(MoveInitializerToSetUpMethodAction.class);

  @Override
  public String getId() {
    return "java.MoveInitializerToSetUpMethodAction";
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
    return JavaIntentionLocalize.moveInitializerToSetUpMethodDescription();
  }

  @Override
  public List<IntentionExample> getExamples() {
    return List.of(new IntentionExample(
      JavaFileType.INSTANCE,
      JavaIntentionLocalize.moveInitializerToSetUpMethodBefore(),
      JavaIntentionLocalize.moveInitializerToSetUpMethodAfter()
    ));
  }

  @Override
  public LocalizeValue getName() {
    return CodeInsightLocalize.intentionMoveInitializerToSetUp();
  }

  @Override
  @RequiredReadAction
  protected @Nullable LocalizeValue getFixName(IntentionContext context, PsiElement element) {
    Project project = context.project();
    boolean isAvailable = super.getFixName(context, element) != null && TestIntegrationUtils.isTest(element);
    if (isAvailable) {
      PsiField field = PsiTreeUtil.getParentOfType(element, PsiField.class);
      LOG.assertTrue(field != null);
      PsiClass aClass = field.getContainingClass();
      LOG.assertTrue(aClass != null);
      PsiElementFactory elementFactory = JavaPsiFacade.getElementFactory(project);
      for (TestFramework framework : TestFramework.EXTENSION_NAME.getExtensionList()) {
        if (framework instanceof JavaTestFramework testFramework && framework.isTestClass(aClass)) {
          try {
            testFramework.createSetUpPatternMethod(elementFactory);
            return getName();
          }
          catch (Exception e) {
            return null;
          }
        }
      }
      return getName();
    }
    return null;
  }

  @Override
  @RequiredReadAction
  protected IntentionPreviewInfo generatePreview(IntentionContext previewContext) {
    return IntentionPreviewInfo.EMPTY;
  }

  @Override
  protected Collection<String> getUnsuitableModifiers() {
    return Arrays.asList(PsiModifier.STATIC, PsiModifier.FINAL);
  }

  @Override
  protected Collection<PsiMethod> getOrCreateMethods(Project project, Editor editor, PsiFile file, PsiClass aClass) {
    PsiMethod setUpMethod = TestFrameworks.getInstance().findOrCreateSetUpMethod(aClass);
    return setUpMethod == null ? Collections.<PsiMethod>emptyList() : Arrays.asList(setUpMethod);
  }
}
