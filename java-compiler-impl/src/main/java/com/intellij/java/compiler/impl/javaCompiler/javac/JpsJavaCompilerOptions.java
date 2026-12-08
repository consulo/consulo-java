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
package com.intellij.java.compiler.impl.javaCompiler.javac;

/**
 * @author nik
 */
public class JpsJavaCompilerOptions
{
	public boolean DEBUGGING_INFO = true;
	public boolean GENERATE_NO_WARNINGS = false;
	public boolean DEPRECATION = true;
	public String ADDITIONAL_OPTIONS_STRING = "";
	public int MAXIMUM_HEAP_SIZE = 128;

	public void copyFrom(JpsJavaCompilerOptions other)
	{
		DEBUGGING_INFO = other.DEBUGGING_INFO;
		GENERATE_NO_WARNINGS = other.GENERATE_NO_WARNINGS;
		DEPRECATION = other.DEPRECATION;
		ADDITIONAL_OPTIONS_STRING = other.ADDITIONAL_OPTIONS_STRING;
		MAXIMUM_HEAP_SIZE = other.MAXIMUM_HEAP_SIZE;
	}
}
