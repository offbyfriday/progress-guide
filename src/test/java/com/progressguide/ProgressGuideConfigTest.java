package com.progressguide;

import static org.junit.Assert.assertNotNull;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import org.junit.Assert;
import org.junit.Test;

public class ProgressGuideConfigTest
{
	/** RuneLite answers for the config through a proxy, which can only return public types. A hidden one stops the client. */
	@Test
	public void everySettingCanBeReadTheWayRuneLiteDoes() throws Exception
	{
		InvocationHandler answers = (proxy, method, args) -> ProgressGuideConfigTest.answer(method);
		ProgressGuideConfig config = (ProgressGuideConfig) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ProgressGuideConfig.class}, answers);
		config.hotkey();
		config.playStyle();
		for (Method setting : ProgressGuideConfig.class.getDeclaredMethods())
		{
			Assert.assertTrue(setting.getName(), setting.getReturnType().isPrimitive() || Modifier.isPublic(setting.getReturnType().getModifiers()));
			assertNotNull(setting.getName(), setting.invoke(config));
		}
	}

	private static Object answer(Method setting)
	{
		return setting.getReturnType() == boolean.class ? (Object) true
			: setting.getReturnType() == PlayStyle.class ? PlayStyle.SAFER : new ProgressGuideConfig()
			{
			}.hotkey();
	}
}
