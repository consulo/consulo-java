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

/*
 * Created by IntelliJ IDEA.
 * User: cdr
 * Date: Jul 20, 2007
 * Time: 2:57:38 PM
 */
package com.intellij.java.impl.codeInsight.intention.impl;

import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.codeInsight.NullableNotNullManager;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.Language;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.util.collection.ArrayUtil;
import consulo.util.lang.Pair;

import java.util.List;

@ExtensionImpl
public class AddNotNullAnnotationIntention extends AddAnnotationIntention {
  @Override
  public String getId() {
    return "java.AddNotNullAnnotationIntention";
  }

  @Override
  public Language getLanguage() {
    return JavaLanguage.INSTANCE;
  }

  @Override
  public LocalizeValue[] getGroupPath() {
    return new LocalizeValue[]{JavaIntentionLocalize.groupControlFlow()};
  }

  @Override
  public LocalizeValue getDescription() {
    return JavaIntentionLocalize.addNotNullAnnotationDescription();
  }

  @Override
  public Pair<String, String[]> getAnnotations(Project project) {
    return new Pair<String, String[]>(NullableNotNullManager.getInstance(project).getDefaultNotNull(), getNullables(project));
  }

  private static String[] getNullables(Project project) {
    List<String> nullables = NullableNotNullManager.getInstance(project).getNullables();
    return ArrayUtil.toStringArray(nullables);
  }
}
