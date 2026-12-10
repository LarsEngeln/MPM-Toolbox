package mpmToolbox.gui.score.interaction;

import java.awt.event.KeyEvent;

/**
 * Interface for handling keyboard input events in the score interaction modes.
 * @author Lars Engeln
 */
public interface KeyInput {
    void keyTyped(KeyEvent keyEvent);
    void keyPressed(KeyEvent keyEvent);
    void keyReleased(KeyEvent keyEvent);
}
