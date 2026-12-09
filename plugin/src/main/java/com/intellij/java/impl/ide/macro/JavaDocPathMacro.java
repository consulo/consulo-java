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
package com.intellij.java.impl.ide.macro;

import com.intellij.java.impl.javadoc.JavadocConfiguration;
import com.intellij.java.impl.javadoc.JavadocGenerationManager;
import consulo.annotation.component.ExtensionImpl;
import consulo.dataContext.DataContext;
import consulo.ide.localize.IdeLocalize;
import consulo.localize.LocalizeValue;
import consulo.pathMacro.Macro;
import consulo.project.Project;

import java.io.File;

@ExtensionImpl
public final class JavaDocPathMacro extends Macro {
    @Override
    public String getName() {
        return "JavaDocPath";
    }

    @Override
    public LocalizeValue getDescription() {
        return IdeLocalize.macroJavadocOutputDirectory();
    }

    @Override
    public String expand(DataContext dataContext) {
        Project project = dataContext.getData(Project.KEY);
        if (project == null) {
            return null;
        }
        JavadocGenerationManager manager = project.getComponent(JavadocGenerationManager.class);
        if (manager == null) {
            return null;
        }
        JavadocConfiguration configuration = manager.getConfiguration();
        return configuration.getOutputDirectory() == null ? null : configuration.getOutputDirectory().replace('/', File.separatorChar);
    }
}
