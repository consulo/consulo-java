/*
 * Copyright 2000-2014 JetBrains s.r.o.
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

package com.intellij.java.impl.usageView;

import com.intellij.java.impl.slicer.DuplicateMap;
import com.intellij.java.impl.slicer.SliceAnalysisParams;
import com.intellij.java.impl.slicer.SlicePanel;
import com.intellij.java.impl.slicer.SliceRootNode;
import com.intellij.java.impl.slicer.SliceUsage;
import consulo.disposer.Disposer;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.psi.PsiElement;
import consulo.project.Project;
import consulo.project.ui.wm.ToolWindowId;
import consulo.project.ui.wm.ToolWindowManager;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.usage.UsageContextPanelBase;
import consulo.usage.UsageInfo;
import consulo.usage.UsageViewPresentation;
import consulo.usage.localize.UsageLocalize;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class UsageContextDataflowToPanel extends UsageContextPanelBase {
    private @Nullable SlicePanel myPanel;

    @RequiredUIAccess
    public UsageContextDataflowToPanel(Project project, UsageViewPresentation presentation) {
        super(project, presentation);
    }

    @Override
    public void dispose() {
        super.dispose();
        myPanel = null;
    }

    @Override
    @RequiredUIAccess
    protected void updateLayoutLater(@Nullable List<? extends UsageInfo> infos) {
        PsiElement element = infos == null || infos.isEmpty() ? null : infos.get(0).getElement();
        if (infos != null && element == null) {
            return;
        }

        SlicePanel oldPanel = myPanel;
        if (element == null) {
            myPanel = null;
            showEmptyText(UsageLocalize.selectTheUsageToPreview());
        }
        else {
            SlicePanel panel = createPanel(element, isDataflowToThis());
            Disposer.register(this, panel);
            myPanel = panel;
            showContent(panel.getUIComponent());
        }
        if (oldPanel != null) {
            Disposer.dispose(oldPanel);
        }
    }

    protected boolean isDataflowToThis() {
        return true;
    }

    private static SliceAnalysisParams createParams(PsiElement element, boolean dataFlowToThis) {
        SliceAnalysisParams params = new SliceAnalysisParams();
        params.scope = new AnalysisScope(element.getProject());
        params.dataFlowToThis = dataFlowToThis;
        params.showInstanceDereferences = true;
        return params;
    }

    @RequiredUIAccess
    protected SlicePanel createPanel(PsiElement element, boolean dataFlowToThis) {
        ToolWindow toolWindow = ToolWindowManager.getInstance(myProject).getToolWindow(ToolWindowId.FIND);
        SliceAnalysisParams params = createParams(element, dataFlowToThis);

        SliceRootNode rootNode = new SliceRootNode(myProject, new DuplicateMap(), SliceUsage.createRootUsage(element, params));

        return new SlicePanel(myProject, dataFlowToThis, rootNode, false, toolWindow) {
            @Override
            public boolean isToShowAutoScrollButton() {
                return false;
            }

            @Override
            public boolean isToShowPreviewButton() {
                return false;
            }

            @Override
            public boolean isToShowCloseButton() {
                return false;
            }

            @Override
            public boolean isAutoScroll() {
                return false;
            }

            @Override
            public void setAutoScroll(boolean autoScroll) {
            }

            @Override
            public boolean isPreview() {
                return false;
            }

            @Override
            public void setPreview(boolean preview) {
            }
        };
    }
}
