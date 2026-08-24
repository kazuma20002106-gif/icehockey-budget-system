package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.SystemSettingMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.UserMapper;
import com.miyazaki.icehockey.budgetsystem.model.SystemSetting;
import com.miyazaki.icehockey.budgetsystem.model.User;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
public class UserSettingService {

    @Autowired private UserMapper userMapper;
    @Autowired private SystemSettingMapper settingMapper;

    private static final String ACTIVE_USER_KEY = "active_user_id";
    private static final String DEFAULT_TRANSPORT_RATE_KEY = "default_transport_rate";
    private static final int DEFAULT_TRANSPORT_RATE_FALLBACK = 18;

    public List<User> getAllUsers() {
        return userMapper.findAll();
    }

    public User getUserById(int id) {
        return userMapper.findById(id);
    }

    public void createUser(User user) {
        userMapper.insert(user);
    }

    public void updateUser(User user) {
        userMapper.update(user);
    }

    public Integer getActiveUserId() {
        SystemSetting s = settingMapper.findByKey(ACTIVE_USER_KEY);
        if (s == null || s.getSettingValue() == null) return null;
        try {
            return Integer.valueOf(s.getSettingValue());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public void setActiveUserId(int userId) {
        SystemSetting s = new SystemSetting();
        s.setSettingKey(ACTIVE_USER_KEY);
        s.setSettingValue(String.valueOf(userId));
        settingMapper.upsert(s);
    }

    public User getActiveUser() {
        Integer id = getActiveUserId();
        if (id == null) return null;
        return userMapper.findById(id);
    }

    /**
     * 自家用車ガソリン単価の既定値（次回以降の新規入力の初期値）。
     * 保存済み交通費の再計算には使わない（Cycle 38）。
     */
    public int getDefaultTransportRate() {
        SystemSetting s = settingMapper.findByKey(DEFAULT_TRANSPORT_RATE_KEY);
        if (s == null || s.getSettingValue() == null) return DEFAULT_TRANSPORT_RATE_FALLBACK;
        try {
            int v = Integer.parseInt(s.getSettingValue());
            return (v >= 1 && v <= 999) ? v : DEFAULT_TRANSPORT_RATE_FALLBACK;
        } catch (NumberFormatException e) {
            return DEFAULT_TRANSPORT_RATE_FALLBACK;
        }
    }

    /**
     * 呼び出し元（ProjectService#saveProject）が事前に1〜999円/kmであることを検証済みの値だけを渡すこと。
     * ここでは再検証しない。
     */
    public void setDefaultTransportRate(int rate) {
        SystemSetting s = new SystemSetting();
        s.setSettingKey(DEFAULT_TRANSPORT_RATE_KEY);
        s.setSettingValue(String.valueOf(rate));
        settingMapper.upsert(s);
    }
}
