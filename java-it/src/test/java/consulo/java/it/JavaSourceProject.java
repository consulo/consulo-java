/*
 * Copyright 2013-2026 consulo.io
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
package consulo.java.it;

import com.intellij.java.language.LanguageLevel;
import com.intellij.java.language.projectRoots.JavaSdkType;
import consulo.application.ReadAction;
import consulo.application.WriteAction;
import consulo.content.bundle.Sdk;
import consulo.content.bundle.SdkTable;
import consulo.it.HeadlessModules;
import consulo.it.HeadlessProjects;
import consulo.java.impl.module.extension.JavaMutableModuleExtensionImpl;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.module.Module;
import consulo.module.content.ModuleRootManager;
import consulo.module.content.layer.ModifiableRootModel;
import consulo.project.Project;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A project with a single file of a module whose SDK is the JDK running the test.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
public final class JavaSourceProject {
    private JavaSourceProject() {
    }

    public static PsiFile open(HeadlessProjects projects, String fileName, String text, LanguageLevel languageLevel)
        throws Exception {
        Path directory = projects.newDirectory();
        Path srcDirectory = Files.createDirectories(directory.resolve("src"));
        Files.writeString(srcDirectory.resolve(fileName), text, StandardCharsets.UTF_8);

        Project project = projects.open(directory);

        VirtualFile root = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(directory);
        assertThat(root).isNotNull();
        VirtualFile srcRoot = root.findChild("src");
        assertThat(srcRoot).isNotNull();

        Module module = HeadlessModules.createModule(project, "main", root);
        HeadlessModules.addSourceRoot(module, srcRoot);

        WriteAction.run(() -> {
            Sdk jdk = JavaSdkType.getDefaultJavaSdkType().createJdk("jdk", System.getProperty("java.home"));
            SdkTable.getInstance().addSdk(jdk);

            ModifiableRootModel rootModel = ModuleRootManager.getInstance(module).getModifiableModel();
            JavaMutableModuleExtensionImpl java = rootModel.getExtensionWithoutCheck("java");
            assertThat(java).as("java extension").isNotNull();
            java.setEnabled(true);
            java.getInheritableSdk().set(null, jdk);
            java.getInheritableLanguageLevel().set(null, languageLevel);
            // only the module settings UI adds the entry of the extension SDK, without it the JDK is not in the classpath
            rootModel.addModuleExtensionSdkEntry(java);
            rootModel.commit();
        });

        HeadlessProjects.awaitIdle(project);

        VirtualFile file = srcRoot.findChild(fileName);
        assertThat(file).isNotNull();
        PsiFile psiFile = ReadAction.compute(() -> PsiManager.getInstance(project).findFile(file));
        assertThat(psiFile).isNotNull();
        return psiFile;
    }
}
