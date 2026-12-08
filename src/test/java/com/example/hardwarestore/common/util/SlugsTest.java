package com.example.hardwarestore.common.util;

import com.example.hardwarestore.common.exception.BadRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SlugsTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CPU                                            | cpu",
            "ASUS ROG Strix B650E-F Gaming WiFi             | asus-rog-strix-b650e-f-gaming-wifi",
            "Corsair Vengeance DDR5 32GB (2x16GB) 6000MHz   | corsair-vengeance-ddr5-32gb-2x16gb-6000mhz",
            "  --G.Skill--                                  | g-skill",
            "WD_BLACK SN850X 1TB                            | wd-black-sn850x-1tb",
            "Bàn phím Đỏ                                    | ban-phim-do",
    })
    void fromName_buildsLowercaseDashedSlug(String name, String expected) {
        assertThat(Slugs.fromName(name)).isEqualTo(expected);
    }

    @Test
    void fromName_withoutLettersOrDigits_throwsBadRequest() {
        assertThatThrownBy(() -> Slugs.fromName("!!! ???")).isInstanceOf(BadRequestException.class);
    }
}
