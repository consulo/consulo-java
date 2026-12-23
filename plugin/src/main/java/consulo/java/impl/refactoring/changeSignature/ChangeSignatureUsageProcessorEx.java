/*
 * Copyright 2013-2014 must-be.org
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

package consulo.java.impl.refactoring.changeSignature;

import consulo.language.editor.refactoring.changeSignature.ChangeInfo;
import consulo.language.editor.refactoring.changeSignature.ChangeSignatureUsageProcessor;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.usage.UsageInfo;
import consulo.util.lang.ref.SimpleReference;

import java.util.concurrent.CompletableFuture;

/**
 * @author VISTALL
 * @since 2014-06-26
 */
public interface ChangeSignatureUsageProcessorEx extends ChangeSignatureUsageProcessor {
    /**
     * Asks the user for the value which each call site passes for a new parameter that has no default value.
     *
     * @return whether the user cancelled the refactoring
     */
    @RequiredUIAccess
    CompletableFuture<Boolean> setupDefaultValuesAsync(ChangeInfo changeInfo, SimpleReference<UsageInfo[]> refUsages, Project project);
}
