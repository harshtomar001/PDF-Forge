package com.harsh.pdfstudio.operations;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Color;
import android.graphics.PointF;
import android.graphics.RectF;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class SignatureOperationTest {

    private static final class RecordingSink implements SignatureOperation.PathSink {
        final List<String> events = new ArrayList<>();

        @Override
        public void moveTo(float x, float y) {
            events.add("M:" + x + "," + y);
        }

        @Override
        public void cubicTo(float x1, float y1, float x2, float y2, float x, float y) {
            events.add("C:" + x + "," + y);
        }
    }

    @Test
    public void mapTo_scalesNormalizedBoundsIntoPageRect() {
        SignatureOperation op = new SignatureOperation(
                Collections.singletonList(Arrays.asList(new PointF(0f, 0f), new PointF(1f, 1f))),
                new RectF(0.25f, 0.5f, 0.75f, 0.75f),
                0.03f,
                Color.BLACK
        );

        RectF dst = op.mapTo(new RectF(100f, 200f, 500f, 1000f));
        assertEquals(200f, dst.left, 0.01f);
        assertEquals(600f, dst.top, 0.01f);
        assertEquals(400f, dst.right, 0.01f);
        assertEquals(800f, dst.bottom, 0.01f);
    }

    @Test
    public void emit_handlesEmptySingleDotAndMultiPointCurve() {
        RectF dst = new RectF(10f, 20f, 110f, 70f);

        RecordingSink emptySink = new RecordingSink();
        SignatureOperation.emit(Collections.emptyList(), dst, emptySink);
        assertTrue(emptySink.events.isEmpty());

        RecordingSink dotSink = new RecordingSink();
        SignatureOperation.emit(Collections.singletonList(new PointF(0.5f, 0.5f)), dst, dotSink);
        assertEquals(2, dotSink.events.size());
        assertEquals("M:60.0,45.0", dotSink.events.get(0));
        assertEquals("C:60.01,45.0", dotSink.events.get(1));

        RecordingSink curveSink = new RecordingSink();
        SignatureOperation.emit(
                Arrays.asList(new PointF(0f, 0f), new PointF(0.5f, 1f), new PointF(1f, 0f)),
                dst,
                curveSink
        );
        assertEquals(3, curveSink.events.size());
        assertEquals("M:10.0,20.0", curveSink.events.get(0));
        assertEquals("C:60.0,70.0", curveSink.events.get(1));
        assertEquals("C:110.0,20.0", curveSink.events.get(2));
    }

    @Test
    public void constructor_defensivelyCopiesBoundsAndStrokes() {
        PointF pt = new PointF(0.1f, 0.2f);
        List<PointF> stroke = new ArrayList<>(Collections.singletonList(pt));
        List<List<PointF>> strokes = new ArrayList<>(Collections.singletonList(stroke));
        RectF bounds = new RectF(0.1f, 0.2f, 0.3f, 0.4f);

        SignatureOperation op = new SignatureOperation(strokes, bounds, 0.02f, Color.BLUE);
        pt.set(0.9f, 0.9f);
        stroke.clear();
        bounds.set(0f, 0f, 1f, 1f);

        assertEquals(1, op.getStrokes().size());
        assertEquals(1, op.getStrokes().get(0).size());
        assertEquals(0.1f, op.getStrokes().get(0).get(0).x, 0.0001f);
        assertEquals(0.1f, op.getBounds().left, 0.0001f);
    }
}
