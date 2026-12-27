/*
 * Copyright 2000-2011 JetBrains s.r.o.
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
package com.intellij.java.impl.psi.codeStyle;

import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleSettingsFacade;
import consulo.annotation.component.ServiceImpl;
import consulo.language.codeStyle.CodeStyleSettingsManager;
import consulo.language.codeStyle.ProjectCodeStyleSettingsManager;
import consulo.language.codeStyle.property.CodeStyleValues;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/**
 * @author yole
 */
@Singleton
@ServiceImpl
public class JavaCodeStyleSettingsFacadeImpl extends JavaCodeStyleSettingsFacade {
  private final CodeStyleSettingsManager myManager;

  @Inject
  public JavaCodeStyleSettingsFacadeImpl(ProjectCodeStyleSettingsManager manager) {
    myManager = manager;
  }

  @Override
  public int getNamesCountToUseImportOnDemand() {
    return getJavaSettings().get(JavaCodeStyle.NAMES_COUNT_TO_USE_IMPORT_ON_DEMAND);
  }

  @Override
  public boolean isToImportInDemand(String qualifiedName) {
    return getJavaSettings().get(JavaCodeStyle.PACKAGES_TO_USE_IMPORT_ON_DEMAND).contains(qualifiedName);
  }

  @Override
  public boolean useFQClassNames() {
    return getJavaSettings().get(JavaCodeStyle.USE_FQ_CLASS_NAMES);
  }

  @Override
  public boolean isJavaDocLeadingAsterisksEnabled() {
    return getJavaSettings().get(JavaCodeStyle.JD_LEADING_ASTERISKS_ARE_ENABLED);
  }

  @Override
  public int getIndentSize() {
    return myManager.getCurrentSettings().getIndentSize(JavaFileType.INSTANCE);
  }

  @Override
  public boolean isGenerateFinalParameters() {
    return getJavaSettings().get(JavaCodeStyle.GENERATE_FINAL_PARAMETERS);
  }

  @Override
  public boolean isGenerateFinalLocals() {
    return getJavaSettings().get(JavaCodeStyle.GENERATE_FINAL_LOCALS);
  }

  @Override
  public boolean isReplaceInstanceofAndCast() {
    return getJavaSettings().get(JavaCodeStyle.REPLACE_INSTANCEOF_AND_CAST);
  }

  @Override
  public boolean isReplaceNullCheck() {
    return getJavaSettings().get(JavaCodeStyle.REPLACE_NULL_CHECK);
  }

  @Override
  public boolean isReplaceSum() {
    return getJavaSettings().get(JavaCodeStyle.REPLACE_SUM);
  }

  private CodeStyleValues getJavaSettings() {
    return JavaCodeStyle.of(myManager.getCurrentSettings());
  }
}
