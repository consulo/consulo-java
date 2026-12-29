/*
 * Copyright 2000-2017 JetBrains s.r.o.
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
package com.intellij.java.debugger.impl.actions;

import com.intellij.java.debugger.impl.DebuggerContextImpl;
import com.intellij.java.debugger.impl.engine.DebugProcessImpl;
import com.intellij.java.debugger.impl.engine.JavaValue;
import com.intellij.java.debugger.impl.engine.events.DebuggerContextCommandImpl;
import com.intellij.java.debugger.impl.settings.NodeRendererSettings;
import com.intellij.java.debugger.impl.settings.UserRenderersConfigurable;
import com.intellij.java.debugger.impl.ui.tree.render.NodeRenderer;
import com.intellij.java.debugger.localize.JavaDebuggerLocalize;
import consulo.annotation.component.ActionImpl;
import consulo.ide.setting.ShowSettingsUtil;
import consulo.internal.com.sun.jdi.Type;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.List;

@ActionImpl(id = "Debugger.CreateRenderer")
public class CreateRendererAction extends AnAction implements AnActionWithSyncUpdate {
    public CreateRendererAction() {
        super(JavaDebuggerLocalize.actionCreateRendererText());
    }

    @Override
    public void update(AnActionEvent e) {
        List<JavaValue> values = ViewAsGroup.getSelectedValues(e);
        if (values.size() != 1) {
            e.getPresentation().setEnabledAndVisible(false);
        }
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent event) {
        DebuggerContextImpl debuggerContext = DebuggerAction.getDebuggerContext(event.getDataContext());
        List<JavaValue> values = ViewAsGroup.getSelectedValues(event);
        if (values.size() != 1) {
            return;
        }

        JavaValue javaValue = values.get(0);

        DebugProcessImpl process = debuggerContext.getDebugProcess();
        if (process == null) {
            return;
        }

        Project project = process.getProject();
        UIAccess uiAccess = UIAccess.current();

        process.getManagerThread().schedule(new DebuggerContextCommandImpl(debuggerContext) {
            @Override
            public void threadAction() {
                Type type = javaValue.getDescriptor().getType();
                String name = type != null ? type.name() : null;
                uiAccess.give(() -> showRenderers(project, name));
            }
        });
    }

    @RequiredUIAccess
    private static void showRenderers(Project project, @Nullable String className) {
        UserRenderersConfigurable configurable = new UserRenderersConfigurable(NodeRendererSettings::getInstance);
        ShowSettingsUtil.getInstance().editConfigurable(
            project,
            configurable,
            () -> {
                if (className != null) {
                    NodeRenderer renderer = NodeRendererSettings.getInstance()
                        .createCompoundTypeRenderer(StringUtil.getShortName(className), className, null, null);
                    renderer.setEnabled(true);
                    configurable.addRenderer(renderer);
                }
            }
        );
    }
}
