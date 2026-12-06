package dev.kensa.output.json

import com.eclipsesource.json.WriterConfig
import dev.kensa.render.Renderers
import dev.kensa.state.CapturedInteractions

/**
 * The report's JSON for these interactions, as a JSON array with one entry per rendered interaction in capture order.
 * Dividers, time-passing notes and the diagram marker are left out.
 *
 * Each entry has `id`, `name`, `from`, `to`, `rendered` (`values` and `attributes`) and `attributes`, plus `seam` when the entry carries one.
 * This is the JSON the report writes for the same interactions.
 *
 * For interactions captured through [dev.kensa.state.CapturedInteractionBuilder], `id` equals the `sequence_diagram_interaction_id`
 * in the SVG from [dev.kensa.render.diagram.SequenceDiagramFactory.create] on the same object. An entry put directly
 * falls back to a hash of its key, which the diagram does not accept.
 *
 * A renderer that throws propagates.
 */
fun CapturedInteractions.reportJson(renderers: Renderers): String =
    JsonTransforms.capturedInteractionsAsJson(entrySet(), renderers).toString(WriterConfig.MINIMAL)
