/*******************************************************************************
 * Copyright (c) 2018, 2025 Remain Software
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     wim.jongman@remainsoftware.com - initial API and implementation
 *******************************************************************************/
package org.eclipse.tips.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;

import org.eclipse.core.runtime.AssertionFailedException;
import org.junit.jupiter.api.Test;
import org.osgi.framework.FrameworkUtil;

public class TipImageURLTest {

	@org.junit.jupiter.api.Test
	public void testTipImage() {
		assertThrows(Exception.class, () -> new TipImage((URL) null));
	}

	@Test
	public void testTipImage3() {
		assertThrows(URISyntaxException.class, () -> new TipImage(new URI("0gl kjfslkfjsl dkfjsldkfjl").toURL()));
	}

	@Test
	public void testTipImage2() throws IOException {
		getTipImage();
	}

	private TipImage getTipImage() throws IOException {
		return new TipImage(imageUrl());
	}

	private static URL imageUrl() {
		return FrameworkUtil.getBundle(TipImageURLTest.class).getEntry("icons/dummy.png");
	}

	@Test
	public void testSetMaxHeight() throws IOException {
		String imgAttributes = new TipImage(imageUrl()).setAspectRatio(2).setMaxHeight(300)
				.getIMGAttributes(200,
				200);
		assertThat(imgAttributes.trim()).isEqualToIgnoringCase("width=\"200\" height=\"100\"");
	}

	@Test
	public void testSetMaxWidth() throws IOException {
		String imgAttributes = new TipImage(imageUrl()).setAspectRatio(1.6).setMaxWidth(200)
				.getIMGAttributes(400,
				300);
		assertThat(imgAttributes.trim()).isEqualToIgnoringCase("width=\"200\" height=\"125\"");
	}

	@Test
	public void testAssertWidth() {
		assertThrows(AssertionFailedException.class,
				() -> new TipImage(imageUrl()).setAspectRatio(0, 100, false));
	}

	@Test
	public void testAssertHeight() {
		assertThrows(AssertionFailedException.class,
				() -> new TipImage(imageUrl()).setAspectRatio(1000, 0, false));
	}

	@Test
	public void testSetAspectRatioIntIntFalse() throws IOException {
		String result = getTipImage().setAspectRatio(200, 50, false).getIMGAttributes(100, 100).trim();
		assertThat(result).isEqualToIgnoringCase("width=\"100\" height=\"25\"");
	}

	@Test
	public void testSetAspectRatioIntIntTrue() throws IOException {
		String result = getTipImage().setAspectRatio(400, 300, true).getIMGAttributes(740, 370).trim();
		assertThat(result).isEqualToIgnoringCase("width=\"400\" height=\"300\"");
	}

	@Test
	public void testSetAspectRatioDouble() throws IOException {
		String result = getTipImage().setAspectRatio(1.5).getIMGAttributes(740, 370).trim();
		assertThat(result).isEqualToIgnoringCase("width=\"555\" height=\"370\"");
	}

	@Test
	public void testGetIMGAttributes() throws IOException {
		String result = getTipImage().setAspectRatio(1.5).getIMGAttributes(740, 370).trim();
		assertThat(result).isEqualToIgnoringCase("width=\"555\" height=\"370\"");
	}

	@Test
	public void testSetExtension() throws IOException {
		assertThat(getTipImage().getBase64Image()).contains("png");
	}

	@Test
	public void testSetExtension2() throws IOException {
		assertThat(getTipImage().setExtension("bmp").getBase64Image()).contains("bmp");
	}
}
