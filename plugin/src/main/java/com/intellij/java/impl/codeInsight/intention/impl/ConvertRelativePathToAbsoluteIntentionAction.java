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
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionExample;
import consulo.localize.LocalizeValue;
import consulo.xml.language.XmlFileType;

import java.util.List;

/**
 * @author spleaner
 */
@ExtensionImpl
public class ConvertRelativePathToAbsoluteIntentionAction extends ConvertAbsolutePathToRelativeIntentionAction {
  @Override
  public String getId() {
    return "java.ConvertRelativePathToAbsoluteIntentionAction";
  }

  @Override
  public Language getLanguage() {
    return JavaLanguage.INSTANCE;
  }

  @Override
  public LocalizeValue[] getGroupPath() {
    return new LocalizeValue[]{JavaIntentionLocalize.groupOther()};
  }

  @Override
  public LocalizeValue getDescription() {
    return JavaIntentionLocalize.convertRelativePathToAbsoluteDescription();
  }

  @Override
  public List<IntentionExample> getExamples() {
    return List.of(new IntentionExample(
      XmlFileType.INSTANCE,
      JavaIntentionLocalize.convertRelativePathToAbsoluteBefore(),
      JavaIntentionLocalize.convertRelativePathToAbsoluteAfter()
    ));
  }

  @Override
  protected boolean isConvertToRelative() {
    return false;
  }
}
