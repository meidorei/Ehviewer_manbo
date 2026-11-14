/*
 * Copyright 2019 Hippo Seven
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.hippo.ehviewer.client.parser;

import static org.junit.Assert.assertEquals;

import com.hippo.ehviewer.client.exception.ParseException;
import java.io.IOException;
import java.io.InputStream;
import okio.BufferedSource;
import okio.Okio;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@Config(manifest = Config.NONE)
@RunWith(RobolectricTestRunner.class)
public class GalleryPageApiParserTest {

  @Test
  public void testParse() throws IOException, ParseException {
    InputStream resource = GalleryPageApiParserTest.class.getResourceAsStream("GalleryPageApiParserTest.json");
    BufferedSource source = Okio.buffer(Okio.source(resource));
    String body = source.readUtf8();

    GalleryPageApiParser.Result result = GalleryPageApiParser.parse(body);
    assertEquals("http://images.example.invalid:8080/h/0000000000000000000000000000000000000002-123456-1280-960-jpg/keystamp=0000000000-0000000000;fileindex=00000002;xres=1280/page-0002.jpg", result.imageUrl);
    assertEquals("test0-000002", result.skipHathKey);
    assertEquals("https://e-hentai.org/fullimg.php?gid=0&page=3&key=fixture0002", result.originImageUrl);
  }
}
