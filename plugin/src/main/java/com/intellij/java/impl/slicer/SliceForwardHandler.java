/*
 * Copyright 2000-2010 JetBrains s.r.o.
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
package com.intellij.java.impl.slicer;

import consulo.disposer.Disposable;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.editor.scope.dialog.ModelScopeItem;
import consulo.language.editor.ui.scope.AnalysisUIOptions;
import consulo.language.editor.ui.scope.BaseAnalysisActionDialog;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;

import java.util.List;

/**
 * @author cdr
 */
public class SliceForwardHandler extends SliceHandler {
  public SliceForwardHandler() {
    super(false);
  }

  @Override
  @RequiredUIAccess
  protected BaseAnalysisActionDialog createDialog(Project project,
                                                  LocalizeValue dialogTitle,
                                                  List<ModelScopeItem> items,
                                                  AnalysisUIOptions analysisUIOptions,
                                                  SliceManager.StoredSettingsBean storedSettingsBean,
                                                  SliceAnalysisParams params) {
    CheckBox showDereferences =
      CheckBox.create(LocalizeValue.localizeTODO("Show method calls and field accesses on variable being analysed"));
    showDereferences.setValue(storedSettingsBean.showDereferences);

    return new BaseAnalysisActionDialog(dialogTitle, SCOPE_TITLE, project, items, analysisUIOptions, true) {
      @Override
      @RequiredUIAccess
      protected void extendMainLayout(VerticalLayout layout, Project project, Disposable uiDisposable) {
        VerticalLayout options = VerticalLayout.create();
        options.add(showDereferences);
        layout.add(LabeledLayout.create(LocalizeValue.localizeTODO("Analysis Options"), options));
      }

      @Override
      @RequiredUIAccess
      protected AnalysisScope getScope(AnalysisScope defaultScope) {
        storedSettingsBean.showDereferences = showDereferences.getValueOrError();
        params.showInstanceDereferences = storedSettingsBean.showDereferences;
        return super.getScope(defaultScope);
      }
    };
  }
}
