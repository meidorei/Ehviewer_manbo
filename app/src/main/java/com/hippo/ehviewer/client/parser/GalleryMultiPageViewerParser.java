/*
 * Copyright 2022 Tarsin Norbin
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

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.alibaba.fastjson.parser.Feature;
import com.hippo.ehviewer.client.exception.ParseException;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class GalleryMultiPageViewerParser {
    private static final Pattern IMAGE_LIST = Pattern.compile(
            "\\b(?:var|let|const)\\s+imagelist\\s*=\\s*(\\[.*?\\])\\s*;", Pattern.DOTALL);
    private static final Pattern TOKEN = Pattern.compile("[0-9a-f]{10}");

    private GalleryMultiPageViewerParser() {}

    /** Keep invalid entries as holes so later tokens still refer to the right page. */
    public static List<String> parsePToken(String body) throws ParseException {
        Matcher list = IMAGE_LIST.matcher(body);
        if (!list.find()) throw new ParseException("Missing MPV image list", null);
        try {
            JSONArray entries = (JSONArray) JSON.parse(list.group(1), Feature.DisableSpecialKeyDetect);
            List<String> result = new ArrayList<>(entries.size());
            for (Object entry : entries) {
                Object key = entry instanceof JSONObject object ? object.get("k") : null;
                result.add(key instanceof String token && TOKEN.matcher(token).matches() ? token : null);
            }
            return result;
        } catch (RuntimeException e) {
            throw new ParseException("Invalid MPV image list", null);
        }
    }
}
