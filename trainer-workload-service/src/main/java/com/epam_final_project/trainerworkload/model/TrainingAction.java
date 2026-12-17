package com.epam_final_project.trainerworkload.model;

/** Last notification applied for a training, kept in {@link TrainerTrainingSummary#getTrainings()}. */
public enum TrainingAction {
    /** The training's duration is counted in its month. */
    ADD,
    /** The training was deleted: its duration is no longer counted (or never was, if the DELETE came first). */
    DELETE
}
