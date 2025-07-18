package studio.jiangnan.system.service;

import studio.jiangnan.system.dto.RegisterDTO;

public interface IUserService {
    /**
     * 用户注册
     * @param registerDTO 注册信息
     */
    void register(RegisterDTO registerDTO);
}