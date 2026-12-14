/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package com.intellij.java.debugger.impl.engine;

import org.jspecify.annotations.Nullable;
import java.util.concurrent.CompletableFuture;
import consulo.annotation.access.RequiredReadAction;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationResult;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigateOptions;
import com.intellij.java.debugger.SourcePosition;
import consulo.codeEditor.Editor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;

/**
 * @author egor
 */
abstract class RemappedSourcePosition extends SourcePosition
{
	private SourcePosition myDelegate;
	private boolean myMapped = false;

	public RemappedSourcePosition(SourcePosition delegate)
	{
		myDelegate = delegate;
	}

	@Override
	public PsiFile getFile()
	{
		return myDelegate.getFile();
	}

	@Override
	public PsiElement getElementAt()
	{
		checkRemap();
		return myDelegate.getElementAt();
	}

	@Override
	public int getLine()
	{
		checkRemap();
		return myDelegate.getLine();
	}

	private void checkRemap()
	{
		if(!myMapped)
		{
			myMapped = true;
			myDelegate = mapDelegate(myDelegate);
		}
	}

	@Override
	public int getOffset()
	{
		checkRemap();
		return myDelegate.getOffset();
	}

	public abstract SourcePosition mapDelegate(SourcePosition original);

	@Override
	public CompletableFuture<@Nullable Editor> openEditorAsync(boolean requestFocus)
	{
		return myDelegate.openEditorAsync(requestFocus);
	}

	@Override
	public boolean equals(Object o)
	{
		return myDelegate.equals(o);
	}

	@Override
	public Coroutine<NavigationRequest, NavigationResult> navigateAsync()
	{
		return myDelegate.navigateAsync();
	}

	@Override
	@RequiredReadAction
	public NavigateOptions calcNavigateOptions()
	{
		return myDelegate.calcNavigateOptions();
	}
}
