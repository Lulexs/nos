#include <errno.h>

#include <zephyr/kernel.h>
#include <zephyr/sys/printk.h>
#include <zephyr/sys/util.h>
#include <zephyr/drivers/gpio.h>
#include <zephyr/drivers/gpio/gpio_emul.h>
#include <zephyr/drivers/sensor.h>
#include <zephyr/drivers/sensor/adltc2990.h>

#include "adltc2990_emul.h"
#include "adltc2990_reg.h"

struct sample_result {
    int temperature_c;
    int status;
};

K_MSGQ_DEFINE(temperature_queue, sizeof(struct sample_result), 4, 1);

K_SEM_DEFINE(sample_due, 0, 32);

static void sampling_timer_expired(struct k_timer *timer)
{
    ARG_UNUSED(timer);
    k_sem_give(&sample_due);
}

K_TIMER_DEFINE(sampling_timer, sampling_timer_expired, NULL);

#define TEMPERATURE_SENSOR_NODE DT_NODELABEL(temperature_sensor)

struct simulated_sample {
    int temperature_c;
    bool busy;
};

static void set_simulated_sample(const struct emul *emulator,
                                 const struct simulated_sample *sample)
{
    uint8_t status = sample->busy ? BIT(0) : 0;

    if (!sample->busy) {
        /* Each register count represents 1/16 degree Celsius. */
        uint16_t raw = (uint16_t)(sample->temperature_c * 16);
        uint8_t msb = (uint8_t)(raw >> 8);
        uint8_t lsb = (uint8_t)raw;

        adltc2990_emul_set_reg(emulator, ADLTC2990_REG_INTERNAL_TEMP_MSB, &msb);
        adltc2990_emul_set_reg(emulator, ADLTC2990_REG_INTERNAL_TEMP_LSB, &lsb);
    }

    adltc2990_emul_set_reg(emulator, ADLTC2990_REG_STATUS, &status);
}

static int read_temperature(const struct device *sensor, int *temperature_c)
{
    struct sensor_value reading;
    bool busy;
    int ret;

    ret = adltc2990_is_busy(sensor, &busy);
    if (ret < 0) {
        return ret;
    }
    if (busy) {
        return -EAGAIN;
    }

    ret = sensor_sample_fetch_chan(sensor, SENSOR_CHAN_DIE_TEMP);
    if (ret < 0) {
        return ret;
    }

    ret = sensor_channel_get(sensor, SENSOR_CHAN_DIE_TEMP, &reading);
    if (ret == 0) {
        *temperature_c = reading.val1;
    }
    return ret;
}

static void sample_temperatures(void *arg1, void *arg2, void *arg3)
{
    ARG_UNUSED(arg1);
    ARG_UNUSED(arg2);
    ARG_UNUSED(arg3);

    const struct device *sensor = DEVICE_DT_GET(TEMPERATURE_SENSOR_NODE);
    const struct emul *emulator = EMUL_DT_GET(TEMPERATURE_SENSOR_NODE);
    static const struct simulated_sample samples[] = {
        { .temperature_c = 28 },
        { .temperature_c = 30 },
        { .temperature_c = 32 },
        { .busy = true },
        { .busy = true },
        { .busy = true },
        { .busy = true },
        { .busy = true },
        { .temperature_c = 29 },
    };

    while (1) {
        for (size_t i = 0; i < ARRAY_SIZE(samples); i++) {
            struct sample_result result = { .status = -ENODEV };

            k_sem_take(&sample_due, K_FOREVER);
            if (device_is_ready(sensor)) {
                set_simulated_sample(emulator, &samples[i]);
                result.status = read_temperature(sensor, &result.temperature_c);
            }

            k_msgq_put(&temperature_queue, &result, K_FOREVER);
        }
    }
}

K_THREAD_DEFINE(sampler, 1024, sample_temperatures, NULL, NULL, NULL, 5, 0, 0);

int main(void)
{
    static const struct gpio_dt_spec temperature_led = GPIO_DT_SPEC_GET(DT_ALIAS(led0), gpios);
    static const struct gpio_dt_spec fault_led = GPIO_DT_SPEC_GET(DT_ALIAS(fault_led), gpios);
    const int threshold_c = 30;
    const unsigned int fault_after = 5;
    unsigned int misses = 0;

    if (!gpio_is_ready_dt(&temperature_led) || !gpio_is_ready_dt(&fault_led)) {
        printk("LED GPIO is not ready\n");
        return 1;
    }

    if (gpio_pin_configure_dt(&temperature_led, GPIO_OUTPUT_INACTIVE) < 0 ||
        gpio_pin_configure_dt(&fault_led, GPIO_OUTPUT_INACTIVE) < 0) {
        printk("Could not configure LED GPIO\n");
        return 1;
    }

    k_timer_start(&sampling_timer, K_MSEC(1), K_SECONDS(1));

    while (1) {
        struct sample_result result;

        k_msgq_get(&temperature_queue, &result, K_FOREVER);

        if (result.status == 0) {
            misses = 0;
            if (gpio_pin_set_dt(&temperature_led,
                                result.temperature_c >= threshold_c) < 0) {
                printk("Could not set temperature LED\n");
                return 1;
            }
        } else if (misses < fault_after) {
            misses++;
        }

        if (gpio_pin_set_dt(&fault_led, misses >= fault_after) < 0) {
            printk("Could not set fault LED\n");
            return 1;
        }

        int temperature_pin = gpio_emul_output_get_dt(&temperature_led);
        int fault_pin = gpio_emul_output_get_dt(&fault_led);

        if (temperature_pin < 0 || fault_pin < 0) {
            printk("Could not read LED GPIO\n");
            return 1;
        }

        if (result.status == 0) {
            printk("Temperature: %d C", result.temperature_c);
        } else if (result.status == -EAGAIN) {
            printk("No fresh sample: sensor busy");
        } else {
            printk("No fresh sample: sensor error %d", result.status);
        }

        printk(" | Misses: %u | Temp GPIO=%d | Fault GPIO=%d\n",
               misses, temperature_pin, fault_pin);
    }
}
