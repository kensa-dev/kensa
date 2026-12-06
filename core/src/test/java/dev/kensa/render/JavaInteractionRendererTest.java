package dev.kensa.render;

import dev.kensa.util.Attributes;
import dev.kensa.util.NamedValue;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static io.kotest.matchers.ShouldKt.shouldBe;

class JavaInteractionRendererTest {

    @Test
    void aRendererImplementingOnlyTheOneArgumentFormCompilesAndWorks() {
        Renderers renderers = new Renderers();
        renderers.addInteractionRenderer(String.class, new InteractionRenderer<String>() {
            @Override
            public List<RenderedInteraction> render(String value, Attributes attributes) {
                return List.of(new RenderedInteraction("Value", value, Language.PlainText));
            }

            @Override
            public List<RenderedAttributes> renderAttributes(String value) {
                return List.of(new RenderedAttributes("Length", Set.of(new NamedValue("length", value.length()))));
            }
        });

        List<RenderedAttributes> expected = List.of(new RenderedAttributes("Length", Set.of(new NamedValue("length", 3))));

        shouldBe(renderers.renderInteractionAttributes("abc"), expected);
        shouldBe(renderers.renderInteractionAttributes("abc", Attributes.Companion.of()), expected);
    }
}
