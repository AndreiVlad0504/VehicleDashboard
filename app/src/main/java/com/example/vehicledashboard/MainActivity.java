package com.example.vehicledashboard;

import android.car.Car;
import android.car.VehiclePropertyIds;
import android.car.hardware.CarPropertyValue;
import android.car.hardware.property.CarPropertyManager;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.constraintlayout.widget.ConstraintSet;
import androidx.core.content.ContextCompat;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "VehicleDashboard";

    // Constante VHAL poziție volan
    private static final int SEAT_ROW_1_LEFT = 1;
    private static final int SEAT_ROW_1_RIGHT = 4;

    // Limite de viteză
    private static final int DEFAULT_LOCATION_SPEED_LIMIT = 50; // Limită implicită locală (km/h)
    private int customSpeedLimit = 0; // 0 = nesetat / mod Auto
    private float currentSpeedKmh = 0f;

    private Car car;
    private CarPropertyManager carPropertyManager;

    private ConstraintLayout mainLayout;
    private LinearLayout cardSpeed;
    private TextView speedText;
    private TextView overspeedAlertText;
    private TextView gearText;
    private TextView fuelText;
    private TextView manufacturerText;
    private TextView speedLimitStatusText;
    private TextView modelYearText;

    private Button btnSpeedMinus;
    private Button btnSpeedReset;
    private Button btnSpeedPlus;

    private float maxFuelCapacity = 0f;
    private int currentDriverSeat = SEAT_ROW_1_LEFT;

    // 1. CALLBACK VITEZĂ (km/h) + MONITORIZARE ȘI ALERTĂ (US3 & US4)
    private final CarPropertyManager.CarPropertyEventCallback speedCallback =
            new CarPropertyManager.CarPropertyEventCallback() {
                @Override
                public void onChangeEvent(CarPropertyValue carPropertyValue) {
                    if (carPropertyValue.getPropertyId() == VehiclePropertyIds.PERF_VEHICLE_SPEED) {
                        Object value = carPropertyValue.getValue();
                        if (value instanceof Number) {
                            float speedMps = ((Number) value).floatValue();
                            currentSpeedKmh = speedMps * 3.6f;
                            runOnUiThread(() -> {
                                speedText.setText(String.format("%.0f", currentSpeedKmh));
                                checkSpeedLimitAlert();
                            });
                        }
                    }
                }

                @Override
                public void onErrorEvent(int propertyId, int areaId) {}
            };

    // 2. CALLBACK TREAPTĂ VITEZĂ
    private final CarPropertyManager.CarPropertyEventCallback gearCallback =
            new CarPropertyManager.CarPropertyEventCallback() {
                @Override
                public void onChangeEvent(CarPropertyValue carPropertyValue) {
                    if (carPropertyValue.getPropertyId() == VehiclePropertyIds.GEAR_SELECTION) {
                        Object value = carPropertyValue.getValue();
                        if (value instanceof Number) {
                            int gear = ((Number) value).intValue();
                            String gearLabel;

                            switch (gear) {
                                case 1: gearLabel = "N"; break;
                                case 2: gearLabel = "R"; break;
                                case 4: gearLabel = "P"; break;
                                case 8: gearLabel = "D"; break;
                                default: gearLabel = String.valueOf(gear); break;
                            }

                            final String displayGear = gearLabel;
                            runOnUiThread(() -> gearText.setText(displayGear));
                        }
                    }
                }

                @Override
                public void onErrorEvent(int propertyId, int areaId) {}
            };

    // 3. CALLBACK NIVEL COMBUSTIBIL
    private final CarPropertyManager.CarPropertyEventCallback fuelCallback =
            new CarPropertyManager.CarPropertyEventCallback() {
                @Override
                public void onChangeEvent(CarPropertyValue carPropertyValue) {
                    if (carPropertyValue.getPropertyId() == VehiclePropertyIds.FUEL_LEVEL) {
                        Object value = carPropertyValue.getValue();
                        if (value instanceof Number) {
                            float fuelVal = ((Number) value).floatValue();
                            float pct;

                            if (maxFuelCapacity > 0) {
                                pct = (fuelVal / maxFuelCapacity) * 100f;
                            } else if (fuelVal <= 100f) {
                                pct = fuelVal;
                            } else {
                                pct = (fuelVal / 60000.0f) * 100f;
                            }

                            final float finalPct = Math.max(0f, Math.min(100f, pct));
                            runOnUiThread(() -> fuelText.setText(String.format("%.0f%%", finalPct)));
                        }
                    }
                }

                @Override
                public void onErrorEvent(int propertyId, int areaId) {}
            };

    // 4. CALLBACK COMBUSTIBIL SCĂZUT
    private final CarPropertyManager.CarPropertyEventCallback fuelLowCallback =
            new CarPropertyManager.CarPropertyEventCallback() {
                @Override
                public void onChangeEvent(CarPropertyValue carPropertyValue) {
                    if (carPropertyValue.getPropertyId() == VehiclePropertyIds.FUEL_LEVEL_LOW) {
                        Object value = carPropertyValue.getValue();
                        if (value instanceof Boolean) {
                            boolean isLow = (Boolean) value;
                            runOnUiThread(() -> fuelText.setText(isLow ? "10%" : "100%"));
                        }
                    }
                }

                @Override
                public void onErrorEvent(int propertyId, int areaId) {}
            };

    // 5. CALLBACK POZIȚIE VOLAN (US1)
    private final CarPropertyManager.CarPropertyEventCallback driverSeatCallback =
            new CarPropertyManager.CarPropertyEventCallback() {
                @Override
                public void onChangeEvent(CarPropertyValue carPropertyValue) {
                    if (carPropertyValue.getPropertyId() == VehiclePropertyIds.INFO_DRIVER_SEAT) {
                        Object value = carPropertyValue.getValue();
                        if (value instanceof Integer) {
                            int seatPosition = (Integer) value;
                            adjustLayoutForDriverSeat(seatPosition);
                        }
                    }
                }

                @Override
                public void onErrorEvent(int propertyId, int areaId) {}
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        mainLayout = findViewById(R.id.main);
        cardSpeed = findViewById(R.id.cardSpeed);
        speedText = findViewById(R.id.speedTextValue);
        overspeedAlertText = findViewById(R.id.overspeedAlertText);
        gearText = findViewById(R.id.gearTextValue);
        fuelText = findViewById(R.id.fuelTextValue);
        manufacturerText = findViewById(R.id.manufacturerTextValue);
        speedLimitStatusText = findViewById(R.id.speedLimitStatusText);
        modelYearText = findViewById(R.id.modelYearTextValue);

        btnSpeedMinus = findViewById(R.id.btnSpeedMinus);
        btnSpeedReset = findViewById(R.id.btnSpeedReset);
        btnSpeedPlus = findViewById(R.id.btnSpeedPlus);

        setupSpeedLimitControls();

        // Click pe Cardul de Viteză pentru testare rapidă LHD <-> RHD (US1)
        cardSpeed.setOnClickListener(v -> {
            int newPosition = (currentDriverSeat == SEAT_ROW_1_LEFT) ? SEAT_ROW_1_RIGHT : SEAT_ROW_1_LEFT;
            adjustLayoutForDriverSeat(newPosition);
        });

        requestCarPermissions();
    }

    // CONTROALE PENTRU LIMITA DE VITEZĂ PERSONALIZATĂ (User Story 2)
    private void setupSpeedLimitControls() {
        btnSpeedPlus.setOnClickListener(v -> {
            if (customSpeedLimit == 0) {
                customSpeedLimit = DEFAULT_LOCATION_SPEED_LIMIT + 10;
            } else {
                customSpeedLimit = Math.min(200, customSpeedLimit + 10);
            }
            updateSpeedLimitUI();
        });

        btnSpeedMinus.setOnClickListener(v -> {
            if (customSpeedLimit == 0) {
                customSpeedLimit = Math.max(20, DEFAULT_LOCATION_SPEED_LIMIT - 10);
            } else {
                customSpeedLimit = Math.max(20, customSpeedLimit - 10);
            }
            updateSpeedLimitUI();
        });

        btnSpeedReset.setOnClickListener(v -> {
            customSpeedLimit = 0; // Resetare pe limita implicită
            updateSpeedLimitUI();
        });

        updateSpeedLimitUI();
    }

    private void updateSpeedLimitUI() {
        if (customSpeedLimit > 0) {
            speedLimitStatusText.setText(customSpeedLimit + " km/h (Custom)");
        } else {
            speedLimitStatusText.setText(DEFAULT_LOCATION_SPEED_LIMIT + " km/h (Default)");
        }
        checkSpeedLimitAlert();
    }

    // MONITORIZARE ȘI ALERTĂ DE VITEZĂ (User Story 3 & 4)
    private void checkSpeedLimitAlert() {
        int activeLimit = (customSpeedLimit > 0) ? customSpeedLimit : DEFAULT_LOCATION_SPEED_LIMIT;

        if (currentSpeedKmh > activeLimit) {
            // Viteză depășită: alertă vizuală roșie
            cardSpeed.setBackgroundColor(Color.parseColor("#B71C1C"));
            overspeedAlertText.setVisibility(View.VISIBLE);
        } else {
            // Viteză normală
            cardSpeed.setBackgroundColor(ContextCompat.getColor(this, R.color.aaos_card_overlay));
            overspeedAlertText.setVisibility(View.GONE);
        }
    }

    private void requestCarPermissions() {
        String[] permissions = {
                Car.PERMISSION_SPEED,
                Car.PERMISSION_POWERTRAIN,
                Car.PERMISSION_ENERGY,
                Car.PERMISSION_CAR_INFO
        };

        boolean needsRequest = false;
        for (String perm : permissions) {
            if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
                needsRequest = true;
                break;
            }
        }

        if (needsRequest) {
            requestPermissions(permissions, 100);
        } else {
            connectToCar();
        }
    }

    private void connectToCar() {
        try {
            car = Car.createCar(this);
            if (car != null) {
                carPropertyManager = (CarPropertyManager) car.getCarManager(Car.PROPERTY_SERVICE);
            }
        } catch (Exception e) {
            Log.e(TAG, "Eroare Car Service", e);
        }

        if (carPropertyManager != null) {
            readInitialCarInfo();
            subscribeToSensors();
        }
    }

    private void readInitialCarInfo() {
        // Capacitate rezervor
        try {
            Float cap = carPropertyManager.getFloatProperty(VehiclePropertyIds.INFO_FUEL_CAPACITY, 0);
            if (cap != null && cap > 0) {
                maxFuelCapacity = cap;
            }
        } catch (Exception ignored) {}

        // Poziție volan / scaun șofer
        try {
            Integer driverSeat = carPropertyManager.getIntProperty(VehiclePropertyIds.INFO_DRIVER_SEAT, 0);
            if (driverSeat != null && driverSeat == SEAT_ROW_1_RIGHT) {
                adjustLayoutForDriverSeat(SEAT_ROW_1_RIGHT);
            } else {
                adjustLayoutForDriverSeat(SEAT_ROW_1_LEFT);
            }
        } catch (Exception e) {
            Log.e(TAG, "Eroare citire INFO_DRIVER_SEAT", e);
            adjustLayoutForDriverSeat(SEAT_ROW_1_LEFT);
        }
    }

    // ADAPTARE LAYOUT VOLAN (User Story 1)
    private void adjustLayoutForDriverSeat(int driverSeat) {
        currentDriverSeat = driverSeat;

        runOnUiThread(() -> {
            ConstraintSet cs = new ConstraintSet();
            cs.clone(mainLayout);

            cs.clear(R.id.cardSpeed, ConstraintSet.START);
            cs.clear(R.id.cardSpeed, ConstraintSet.END);

            cs.clear(R.id.cardFuel, ConstraintSet.START);
            cs.clear(R.id.cardFuel, ConstraintSet.END);

            cs.clear(R.id.cardManufacturer, ConstraintSet.START);
            cs.clear(R.id.cardManufacturer, ConstraintSet.END);

            cs.clear(R.id.cardModelYear, ConstraintSet.START);
            cs.clear(R.id.cardModelYear, ConstraintSet.END);

            if (driverSeat == SEAT_ROW_1_RIGHT) {
                Toast.makeText(this, "Volan pe DREAPTA (RHD)", Toast.LENGTH_SHORT).show();

                // Card Speed -> Coloana 3 (Dreapta)
                cs.connect(R.id.cardSpeed, ConstraintSet.START, R.id.verticalGuideline2, ConstraintSet.START);
                cs.connect(R.id.cardSpeed, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END);

                // Card Fuel -> Coloana 1 (Stânga)
                cs.connect(R.id.cardFuel, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START);
                cs.connect(R.id.cardFuel, ConstraintSet.END, R.id.verticalGuideline1, ConstraintSet.START);

                // Card Manufacturer -> Coloana 3 (Dreapta)
                cs.connect(R.id.cardManufacturer, ConstraintSet.START, R.id.verticalGuideline2, ConstraintSet.START);
                cs.connect(R.id.cardManufacturer, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END);

                // Card Model Year -> Coloana 1 (Stânga)
                cs.connect(R.id.cardModelYear, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START);
                cs.connect(R.id.cardModelYear, ConstraintSet.END, R.id.verticalGuideline1, ConstraintSet.START);

            } else {
                Toast.makeText(this, "Volan pe STANGA (LHD)", Toast.LENGTH_SHORT).show();

                // Card Speed -> Coloana 1 (Stânga)
                cs.connect(R.id.cardSpeed, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START);
                cs.connect(R.id.cardSpeed, ConstraintSet.END, R.id.verticalGuideline1, ConstraintSet.START);

                // Card Fuel -> Coloana 3 (Dreapta)
                cs.connect(R.id.cardFuel, ConstraintSet.START, R.id.verticalGuideline2, ConstraintSet.START);
                cs.connect(R.id.cardFuel, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END);

                // Card Manufacturer -> Coloana 1 (Stânga)
                cs.connect(R.id.cardManufacturer, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START);
                cs.connect(R.id.cardManufacturer, ConstraintSet.END, R.id.verticalGuideline1, ConstraintSet.START);

                // Card Model Year -> Coloana 3 (Dreapta)
                cs.connect(R.id.cardModelYear, ConstraintSet.START, R.id.verticalGuideline2, ConstraintSet.START);
                cs.connect(R.id.cardModelYear, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END);
            }

            cs.applyTo(mainLayout);
        });
    }

    private void subscribeToSensors() {
        try {
            carPropertyManager.subscribePropertyEvents(VehiclePropertyIds.PERF_VEHICLE_SPEED, CarPropertyManager.SENSOR_RATE_NORMAL, speedCallback);
        } catch (Exception ignored) {}

        try {
            carPropertyManager.subscribePropertyEvents(VehiclePropertyIds.GEAR_SELECTION, CarPropertyManager.SENSOR_RATE_NORMAL, gearCallback);
        } catch (Exception ignored) {}

        try {
            carPropertyManager.subscribePropertyEvents(VehiclePropertyIds.FUEL_LEVEL, CarPropertyManager.SENSOR_RATE_NORMAL, fuelCallback);
        } catch (Exception ignored) {}

        try {
            carPropertyManager.subscribePropertyEvents(VehiclePropertyIds.FUEL_LEVEL_LOW, CarPropertyManager.SENSOR_RATE_NORMAL, fuelLowCallback);
        } catch (Exception ignored) {}

        try {
            carPropertyManager.subscribePropertyEvents(VehiclePropertyIds.INFO_DRIVER_SEAT, CarPropertyManager.SENSOR_RATE_NORMAL, driverSeatCallback);
        } catch (Exception ignored) {}
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 100) {
            connectToCar();
        }
    }

    @Override
    protected void onDestroy() {
        if (carPropertyManager != null) {
            try {
                carPropertyManager.unsubscribePropertyEvents(VehiclePropertyIds.PERF_VEHICLE_SPEED, speedCallback);
                carPropertyManager.unsubscribePropertyEvents(VehiclePropertyIds.GEAR_SELECTION, gearCallback);
                carPropertyManager.unsubscribePropertyEvents(VehiclePropertyIds.FUEL_LEVEL, fuelCallback);
                carPropertyManager.unsubscribePropertyEvents(VehiclePropertyIds.FUEL_LEVEL_LOW, fuelLowCallback);
                carPropertyManager.unsubscribePropertyEvents(VehiclePropertyIds.INFO_DRIVER_SEAT, driverSeatCallback);
            } catch (Exception ignored) {}
        }
        if (car != null && car.isConnected()) {
            car.disconnect();
        }
        super.onDestroy();
    }
}