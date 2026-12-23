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
 * User: anna
 * Date: 15-May-2008
 */
package com.intellij.java.impl.refactoring.extractMethod;

import consulo.ui.annotation.RequiredUIAccess;

import java.util.concurrent.CompletableFuture;

import com.intellij.java.analysis.impl.refactoring.util.VariableData;
import com.intellij.java.language.psi.PsiModifier;
import com.intellij.java.language.psi.PsiType;

public interface AbstractExtractDialog {
  String getChosenMethodName();

  VariableData[] getChosenParameters();

  @PsiModifier.ModifierConstant
  String getVisibility();

  boolean isMakeStatic();

  boolean isChainedConstructor();

  PsiType getReturnType();

  /**
   * Shows the dialog.
   *
   * @return whether the user confirmed it
   */
  @RequiredUIAccess
  CompletableFuture<Boolean> showAndGetAsync();
}