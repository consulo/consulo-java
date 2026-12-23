/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package com.intellij.java.impl.refactoring.ui;

import org.jspecify.annotations.Nullable;
import consulo.ui.TextItemPresentation;
import consulo.annotation.access.RequiredReadAction;
import com.intellij.java.language.psi.PsiClass;
import consulo.component.util.Iconable;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.icon.IconDescriptorUpdaters;
import consulo.ui.ex.awt.ListCellRendererWrapper;
import consulo.ui.ex.awtUnsafe.TargetAWT;

import javax.swing.*;

/**
 * Renders a list cell which contains a class.
 *
 * @author dsl
 *         Date: 18.06.2002
 */
public class ClassCellRenderer extends ListCellRendererWrapper<PsiClass>
{
	private final boolean myShowReadOnly;

	public ClassCellRenderer(ListCellRenderer original)
	{
		super();
		myShowReadOnly = true;
	}

	@Override
	public void customize(JList list, PsiClass aClass, int index, boolean selected, boolean hasFocus)
	{
		if(aClass != null)
		{
			setText(getClassText(aClass));

			int flags = Iconable.ICON_FLAG_VISIBILITY;
			if(myShowReadOnly)
			{
				flags |= Iconable.ICON_FLAG_READ_STATUS;
			}
			setIcon(TargetAWT.to(IconDescriptorUpdaters.getIcon(aClass, flags)));
		}
	}

	/**
	 * The same presentation for a uni UI list or combo box.
	 */
	@RequiredReadAction
	public static void render(TextItemPresentation presentation, @Nullable PsiClass aClass)
	{
		if(aClass != null)
		{
			presentation.withIcon(IconDescriptorUpdaters.getIcon(aClass, Iconable.ICON_FLAG_VISIBILITY | Iconable.ICON_FLAG_READ_STATUS));
			presentation.append(getClassText(aClass));
		}
	}

	private static String getClassText(PsiClass aClass)
	{
		String qualifiedName = aClass.getQualifiedName();
		if(qualifiedName != null)
		{
			return qualifiedName;
		}

		String name = aClass.getName();
		if(name != null)
		{
			return name;
		}

		return RefactoringLocalize.anonymousClassText().get();
	}
}
