package com.mediwise.vo;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ReminderVO {
    private Long id;
    private String ownerUserId;
    private Long userMedicineId;
    private String medicineName;
    private String time;
    private String startDate;
    private String doseValue;
    private String doseUnit;
    private String doseText;
    private String repeatMode;
    private String customWeekdays;
    private Boolean notifyRing;
    private Boolean notifyVibrate;
    private Integer dailyFrequency;
    private String mealTiming;
    private String planId;
}
