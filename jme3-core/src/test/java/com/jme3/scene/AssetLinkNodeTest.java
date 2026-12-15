/*
 * Copyright (c) 2009-2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.scene;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.ModelKey;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.export.JmeExporter;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.export.binary.BinaryLoader;
import com.jme3.util.clone.Cloner;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AssetLinkNodeTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void detachByKeyTargetsOnlyTheClonedChild(boolean cloneMaterials) {
        var source = new AssetLinkNode();
        var first = new ModelKey("first.j3o");
        var second = new ModelKey("second.j3o");
        source.attachLinkedChild(new Node("a"), first);
        source.attachLinkedChild(new Node("b"), second);
        source.swapChildren(0, 1);
        source.attachChild(new Node("ordinary"));

        var copy = (AssetLinkNode) source.clone(cloneMaterials);
        var child = copy.getChild("a");
        assertNotSame(source.getChild("a"), child);
        copy.detachLinkedChild(first);
        assertNull(child.getParent());
        assertSame(copy, copy.getChild("b").getParent());
        copy.detachLinkedChildren();
        assertEquals(1, copy.getQuantity());
        assertEquals("ordinary", copy.getChild(0).getName());
        assertEquals(3, source.getQuantity());
        assertEquals(2, source.getAssetLoaderKeys().size());
    }

    @Test
    void cloningDoesNotFollowAChildThatWasMovedElsewhere() {
        var node = new AssetLinkNode();
        var child = new Node("moved");
        node.attachLinkedChild(child, new ModelKey("part.j3o"));
        var other = new Node();
        other.attachChild(child);

        var cloner = new Cloner();
        var copy = cloner.clone(node);
        assertEquals(0, copy.getQuantity());
        assertEquals(1, copy.getAssetLoaderKeys().size());
        assertFalse(cloner.isCloned(child));
    }

    @Test
    void reloadOfCachedModelDoesNotAppendAnotherLinkedChild(@TempDir Path folder) throws IOException {
        var assets = new DesktopAssetManager(false);
        assets.registerLocator(folder.toString(), FileLocator.class);
        assets.registerLoader(BinaryLoader.class, "j3o");
        var key = new ModelKey("part.j3o");
        var exporter = new BinaryExporter();
        exporter.save(new Node("part"), folder.resolve(key.getName()).toFile());
        exporter.save(new AssetLinkNode(key), folder.resolve("assembly.j3o").toFile());

        var first = (AssetLinkNode) assets.loadModel("assembly.j3o");
        var second = (AssetLinkNode) assets.loadModel("assembly.j3o");
        var previous = second.getChild(0);
        second.attachLinkedChildren(assets);
        assertEquals(1, second.getQuantity());
        assertNull(previous.getParent());
        assertNotSame(previous, second.getChild(0));
        assertEquals(1, first.getQuantity());
        assertSame(first, first.getChild(0).getParent());
    }

    @Test
    void failedExportPreservesTheLiveChildren() {
        var node = new AssetLinkNode();
        var child = new Node("live");
        node.attachLinkedChild(child, new ModelKey("part.j3o") {
            @Override
            public void write(JmeExporter exporter) throws IOException {
                throw new IOException("Cannot export model key");
            }
        });
        var exporter = new BinaryExporter();
        assertThrows(IOException.class, () -> exporter.save(node, new ByteArrayOutputStream()));
        assertEquals(1, node.getQuantity());
        assertSame(child, node.getChild(0));
        assertSame(node, child.getParent());
    }
}
